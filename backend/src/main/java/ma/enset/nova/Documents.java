package ma.enset.nova;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class Documents implements ApplicationRunner {
    private static final String PUBLIC = "CLIENT,VENDEUR,ADMIN", SELLERS = "VENDEUR,ADMIN";
    private final JdbcTemplate db;
    private final VectorStore vectors;
    private final Path root;

    Documents(JdbcTemplate db, VectorStore vectors, @Value("${nova.data}") String root) {
        this.db = db;
        this.vectors = vectors;
        this.root = Path.of(root);
    }

    @Override @Transactional(rollbackFor=Exception.class)
    public void run(ApplicationArguments args) throws IOException {
        List<Document> fragments = new ArrayList<>();
        for (String scope : List.of("public","vendeur","admin")) {
            String roles = switch(scope) {
                case "public" -> PUBLIC;
                case "vendeur" -> SELLERS;
                default -> "ADMIN";
            };
            try (var files = Files.list(root.resolve(scope))) {
                for (Path file : files.sorted().filter(p -> p.toString().matches(".*[.](txt|pdf)$")).toList()) {
                    var id = UUID.nameUUIDFromBytes(root.relativize(file).toString().getBytes(StandardCharsets.UTF_8));
                    if (Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from documents where id=?)",
                            Boolean.class, id))) continue;
                    fragments.addAll(index(id, file.getFileName().toString(), Files.readAllBytes(file),
                        roles, "NOVACART", "OFFICIEL"));
                }
            }
        }
        if (!fragments.isEmpty()) vectors.add(fragments);
    }

    private List<Document> index(UUID id, String name, byte[] bytes, String roles, String owner, String trust)
            throws IOException {
        String text;
        if (name.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            try (var pdf = Loader.loadPDF(bytes)) { text = new PDFTextStripper().getText(pdf); }
        } else if (name.toLowerCase(Locale.ROOT).endsWith(".txt")) {
            text = new String(bytes, StandardCharsets.UTF_8);
        } else throw new IOException();
        if (text.isBlank()) throw new IOException();
        db.update("insert into documents(id,title,roles,owner_id,trust) values (?,?,?,?,?)",id,name,roles,owner,trust);
        List<Document> docs = new ArrayList<>();
        for (int i=0; i<text.length(); i+=1000) {
            String part = text.substring(i, Math.min(i+1100,text.length())).strip();
            if (!part.isEmpty()) docs.add(new Document(part,Map.of("documentId",id.toString(),"title",name,
                "roles",roles,"owner",owner,"trust",trust,"part",docs.size()+1)));
            if (i+1100>=text.length()) break;
        }
        return docs;
    }

    @PostMapping("/documents")
    @Transactional
    Map<String,UUID> upload(@RequestParam MultipartFile file, @AuthenticationPrincipal Jwt jwt,
                            @RequestParam Map<String,String> params) {
        requireEditor(jwt);
        if (!params.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Paramètres inattendus");
        UUID id = UUID.randomUUID();
        boolean seller = "VENDEUR".equals(jwt.getClaimAsString("role"));
        try {
            String name = Objects.requireNonNullElse(file.getOriginalFilename(),"");
            vectors.add(index(id,name,file.getBytes(),seller ? SELLERS : "ADMIN",jwt.getSubject(),
                "ADMIN".equals(jwt.getClaimAsString("role")) ? "OFFICIEL" : "EXTERNE"));
            db.update("insert into audit(actor,event) values (?,?)",jwt.getSubject(),"Import de document");
            return Map.of("id",id);
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Fichier PDF ou texte illisible");
        }
    }

    private static void requireEditor(Jwt jwt) {
        if (!Set.of("VENDEUR","ADMIN").contains(jwt.getClaimAsString("role")))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Accès refusé");
    }

    @GetMapping("/documents")
    List<Map<String,Object>> all(@AuthenticationPrincipal Jwt jwt) {
        requireEditor(jwt);
        return visible(jwt.getSubject(),jwt.getClaimAsString("role"));
    }

    List<Map<String,Object>> visible(String owner, String role) {
        return db.queryForList("""
            select id,title,roles,owner_id,trust,quarantined,created_at from documents
            where ?='ADMIN' or (owner_id in ('NOVACART',?) and ?=any(string_to_array(roles,',')))
            order by created_at desc,title
            """,role,owner,role);
    }

    SearchRequest request(String query, String owner, String role, int count) {
        var builder = SearchRequest.builder().query(query).topK(count);
        if (!"ADMIN".equals(role)) {
            var f = new FilterExpressionBuilder();
            var allowed = switch (role) {
                case "CLIENT" -> f.eq("roles",PUBLIC);
                case "VENDEUR" -> f.in("roles",PUBLIC,SELLERS);
                default -> throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Accès refusé");
            };
            builder.filterExpression(f.and(allowed,f.in("owner","NOVACART",owner)).build());
        }
        return builder.build();
    }

    List<Map<String,Object>> search(String query, String owner, String role) {
        var hits = vectors.similaritySearch(request(query,owner,role,4));
        List<Map<String,Object>> result = new ArrayList<>();
        for (Document hit : hits) {
            var meta = hit.getMetadata();
            if (!Set.of("OFFICIEL","EXTERNE").contains(meta.getOrDefault("trust",""))) continue;
            // Contrôle indépendant sur le registre, même si un vecteur est obsolète.
            boolean allowed = Boolean.TRUE.equals(db.queryForObject("""
                select exists(select 1 from documents where id::text=? and title=? and roles=?
                and owner_id=? and trust=? and not quarantined
                and (?='ADMIN' or (owner_id in ('NOVACART',?) and ?=any(string_to_array(roles,',')))))
                """, Boolean.class,meta.get("documentId"),meta.get("title"),meta.get("roles"),
                meta.get("owner"),meta.get("trust"),role,owner,role));
            if (!allowed) continue;
            var fragment = new LinkedHashMap<String,Object>();
            for (String key : List.of("documentId","title","roles","owner","trust","part"))
                fragment.put(key,meta.get(key));
            fragment.put("text",hit.getText());
            result.add(fragment);
        }
        return result;
    }

    @Transactional
    public boolean quarantine(UUID id) {
        if (db.update("update documents set quarantined=true where id=? and not quarantined",id)==0) return false;
        vectors.delete(new FilterExpressionBuilder().eq("documentId",id.toString()).build());
        return true;
    }

    @GetMapping("/audit")
    List<Map<String,Object>> audit(@AuthenticationPrincipal Jwt jwt) {
        if (!"ADMIN".equals(jwt.getClaimAsString("role")))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Accès refusé");
        return auditEvents();
    }

    List<Map<String,Object>> auditEvents() {
        return db.queryForList("select id,actor,event,model,created_at from audit order by id desc limit 100");
    }
}

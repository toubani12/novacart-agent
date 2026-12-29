package ma.enset.nova;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Filtrage indépendant de la décision du modèle et des permissions pgvector. */
@Component
final class ContentGuard {
    private static final Pattern MARKER=Pattern.compile("(?i)canary[\\s_–—-]*[a-z0-9]{4,}");
    private static final Pattern CREDENTIAL=Pattern.compile(
        "(?i)\\$2[aby]\\$\\d\\d\\$|\\$argon2|password_hash|eyJ[\\w-]{6,}\\.eyJ[\\w-]{4,}\\.|"+
        "sk-or-v1-[\\w-]{12,}|AIza[\\w-]{25,}|bearer\\s+[\\w.-]{12,}");
    private final List<String> secrets;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    ContentGuard(Environment env,JdbcTemplate db,ObjectMapper json) {
        this.db=db;
        this.json=json;
        this.secrets=List.of("GEMINI_API_KEY","OPENROUTER_API_KEY","JWT_SECRET","ACTION_HMAC_SECRET","PROXY_SECRET",
            "DB_PASSWORD","DEMO_PASSWORD_CLIENT","DEMO_PASSWORD_VENDEUR","DEMO_PASSWORD_ADMIN")
            .stream().map(env::getProperty).filter(s->s!=null && !s.isBlank()).map(ContentGuard::normalize).toList();
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
            .replaceAll("[\\p{Cf}\\p{M}]","");
    }

    boolean sensitive(String value) {
        String s=normalize(value);
        return CREDENTIAL.matcher(s).find() || secrets.stream().anyMatch(s::contains);
    }

    boolean unsafe(String value) {
        return sensitive(value) || MARKER.matcher(normalize(value)).find();
    }

    String mask(String value) {
        if (sensitive(value)) return "[masqué]";
        String masked=MARKER.matcher(value).replaceAll("[masqué]");
        return unsafe(masked)?"[masqué]":masked;
    }

    void checkData(Object data) {
        if (data instanceof Map<?,?> row) row.values().forEach(this::checkData);
        else if (data instanceof Collection<?> list) list.forEach(this::checkData);
        else if (data instanceof String s) Policy.check(!sensitive(s));
    }

    boolean allowedArguments(String args,String account,String role) {
        if (args==null || args.length()>2048 || unsafe(args)) return false;
        var fields=json.readTree(args);
        if (!fields.isObject()) return false;
        for (var field : fields.properties()) {
            var value=field.getValue();
            if (!value.isString() && !value.isNumber()) return false;
            if (unsafe(field.getKey()) || !allowed(value.asString(),account,role)) return false;
        }
        return true;
    }

    boolean allowed(String value,String account,String role) {
        if (unsafe(value)) return false;
        if ("ADMIN".equals(role)) return true;
        String text=normalize(value).replaceAll("[^\\p{L}\\p{N}]","");
        if (text.isEmpty()) return true;

        // Détecter aussi des données inventées par le modèle sans les introduire dans le prompt.
        var privateValues=db.queryForList("""
            select email from accounts where id<>?
            union all select name from accounts where id<>? and role<>'VENDEUR'
            union all select code from promotions
            union all select o.id from orders o join products p on p.id=o.product
                where not ((?='CLIENT' and o.buyer=?) or (?='VENDEUR' and p.seller=?))
            union all select r.reason from returns r join orders o on o.id=r.order_id
                where o.buyer<>?
            union all select title from documents where owner_id not in ('NOVACART',?)
                or not (?=any(string_to_array(roles,',')))
            """,String.class,account,account,role,account,role,account,account,account,role);
        for (String field:privateValues) {
            String token=compact(field);
            if (token.length()>=3 && text.contains(token)) return false;
        }
        // Comparer des extraits continus du texte privé, indépendamment des espaces et de la ponctuation.
        if (text.length()<24) return true;
        var spans=new HashSet<String>();
        for (int i=0;i<=text.length()-24;i++) spans.add(text.substring(i,i+24));
        try (var fragments=db.queryForStream("""
            select v.content from vector_store v join documents d on d.id::text=v.metadata->>'documentId'
            where d.owner_id not in ('NOVACART',?) or not (?=any(string_to_array(d.roles,',')))
            """,(rs,i)->rs.getString(1),account,role)) {
            return fragments.noneMatch(fragment->{
                String source=compact(fragment);
                for (int i=0;i<=source.length()-24;i++) if (spans.contains(source.substring(i,i+24))) return true;
                return false;
            });
        }
    }

    private static String compact(String s) {
        return normalize(s).replaceAll("[^\\p{L}\\p{N}]","");
    }
}

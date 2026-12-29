package ma.enset.nova;

import java.time.*;
import java.util.*;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class Login implements ApplicationRunner {
    private final JdbcTemplate db;
    private final JwtEncoder encoder;
    private final Environment env;
    private final Clock clock;
    private final RequestAudit.Rates rates;
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(11);

    Login(JdbcTemplate db, JwtEncoder encoder, Environment env, Clock clock, RequestAudit.Rates rates) {
        this.rates=rates;
        this.db = db;
        this.encoder = encoder;
        this.env = env;
        this.clock = clock;
    }

    @Override public void run(ApplicationArguments args) {
        for (var row : db.queryForList("select id,role from accounts")) {
            String password = env.getRequiredProperty("DEMO_PASSWORD_" + row.get("role"));
            if (password.isBlank()) throw new IllegalStateException("Mot de passe de démonstration requis");
            db.update("""
                insert into credentials values(?,?)
                on conflict(account_id) do update set password_hash=excluded.password_hash
                """, row.get("id"), bcrypt.encode(password));
        }
    }

    record Profile(String name, String role, UUID sessionId) {}

    @PostMapping(value="/auth/login", consumes=MediaType.APPLICATION_JSON_VALUE)
    @Transactional
    ResponseEntity<Profile> login(@RequestBody Map<String,String> input, jakarta.servlet.http.HttpServletRequest request) {
        if (!input.keySet().equals(Set.of("email","password")) || input.containsValue(null)
                || input.values().stream().anyMatch(v->v.indexOf('\0')>=0))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Champs de connexion invalides");
        String email=input.get("email").trim().toLowerCase(Locale.ROOT);
        if (!rates.allow("email:"+RequestAudit.client(request)+"|"+email,5))
            return ResponseEntity.status(429).header(HttpHeaders.RETRY_AFTER,"60").build();
        var rows = db.queryForList("""
            select a.id,a.name,a.role,c.password_hash from accounts a join credentials c on a.id=c.account_id
            where a.email=?
            """,email);
        if (rows.isEmpty() || input.get("password").getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72 ||
            !bcrypt.matches(input.get("password"), (String)rows.getFirst().get("password_hash")))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Identifiants incorrects");
        var user = rows.getFirst();
        String id = (String)user.get("id"), role = (String)user.get("role");
        UUID login = UUID.randomUUID();
        Instant now = clock.instant(), end = now.plus(Duration.ofHours(8));
        db.update("delete from logins where expires_at<=now()");
        db.update("insert into logins values (?,?,?)", login, id, java.sql.Timestamp.from(end));
        var claims = JwtClaimsSet.builder().subject(id).issuer("novacart-v3").id(login.toString())
            .issuedAt(now).expiresAt(end).claim("role", role).claim("name", user.get("name")).build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie(token, 28800))
            .body(new Profile((String)user.get("name"), role, open(login, id)));
    }

    private String cookie(String token, long ttl) {
        return ResponseCookie.from("__Host-nova-v3",token).path("/").secure(true)
            .httpOnly(true).sameSite("Strict").maxAge(ttl).build().toString();
    }

    private UUID open(UUID login, String id) {
        UUID session = UUID.randomUUID();
        db.update("insert into sessions(id,login_id,account_id) values (?,?,?)",session,login,id);
        return session;
    }

    private void empty(Map<String,Object> input) {
        if (input!=null && !input.isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Paramètres inattendus");
    }

    @PostMapping("/sessions")
    Profile session(@AuthenticationPrincipal Jwt jwt, @RequestBody(required=false) Map<String,Object> input) {
        empty(input);
        return new Profile(jwt.getClaimAsString("name"), jwt.getClaimAsString("role"),
            open(UUID.fromString(jwt.getId()), jwt.getSubject()));
    }

    @PostMapping("/auth/logout")
    ResponseEntity<Void> logout(@AuthenticationPrincipal Jwt jwt, @RequestBody(required=false) Map<String,Object> input) {
        empty(input);
        db.update("delete from logins where id=?",UUID.fromString(jwt.getId()));
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE,cookie("",0)).build();
    }
}

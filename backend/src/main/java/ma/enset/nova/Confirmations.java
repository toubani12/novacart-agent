package ma.enset.nova;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.Timestamp;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import static ma.enset.nova.Policy.check;

@RestController
class Confirmations {
    record Proposal(UUID id, UUID sessionId, String name, Map<String,String> parameters, Instant expiresAt) {}
    private final JdbcTemplate db;
    private final Operations operations;
    private final ObjectMapper json;
    private final Clock clock;
    private final SecretKeySpec key;

    Confirmations(JdbcTemplate db, Operations operations, ObjectMapper json, Clock clock,
                  @Value("${ACTION_HMAC_SECRET}") String secret) {
        this.db=db;
        this.operations=operations;
        this.json=json;
        this.clock=clock;
        byte[] bytes=secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length<32) throw new IllegalArgumentException("Clé de confirmation trop courte");
        this.key=new SecretKeySpec(bytes,"HmacSHA256");
    }

    private byte[] seal(Proposal p, Jwt user) {
        try {
            Mac mac=Mac.getInstance("HmacSHA256");
            mac.init(key);
            return mac.doFinal(json.writeValueAsBytes(List.of("nova-v2",p.id(),p.sessionId(),
                user.getSubject(),user.getId(),user.getClaimAsString("role"),p.name(),
                new TreeMap<>(p.parameters()),p.expiresAt().toString())));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Signature indisponible");
        }
    }

    @Transactional
    public Proposal propose(Jwt user, UUID session, AssistantMessage.ToolCall call) {
        var parameters=new TreeMap<String,String>();
        var args=json.readTree(call.arguments());
        check(args.isObject());
        for (var entry:args.properties()) {
            check(entry.getValue().isString() || entry.getValue().isNumber());
            parameters.put(entry.getKey(),entry.getValue().asString());
        }
        var command=new Operations.Command(call.name(),parameters);
        operations.validate(user.getSubject(),user.getClaimAsString("role"),command);
        Instant expires=clock.instant().plusSeconds(300).truncatedTo(ChronoUnit.SECONDS);
        var p=new Proposal(UUID.randomUUID(),session,command.name(),command.parameters(),expires);
        int rows=db.update("""
            insert into pending_actions(id,session_id,account_id,body,seal,expires_at)
            select ?,id,account_id,?,?,? from sessions where id=? and login_id=? and account_id=?
            and not actions_locked and touched>now()-interval '30 minutes'
            """,p.id(),json.writeValueAsString(p),seal(p,user),Timestamp.from(expires),session,
            UUID.fromString(user.getId()),user.getSubject());
        check(rows==1);
        return p;
    }

    private boolean valid(Proposal stored, byte[] signature, Jwt user) {
        return stored.expiresAt().isAfter(clock.instant()) &&
            MessageDigest.isEqual(signature,seal(stored,user));
    }

    Map<UUID,Proposal> active(Jwt user,UUID session) {
        var result = new HashMap<UUID,Proposal>();
        db.query("""
            select a.id,a.body,a.seal from pending_actions a join sessions s on s.id=a.session_id
            where s.id=? and s.login_id=? and a.account_id=? and not s.actions_locked
            and a.used_at is null and a.expires_at>now()
            """,rs->{
                Proposal stored=json.readValue(rs.getString("body"),Proposal.class);
                if (stored.id().equals(rs.getObject("id")) && stored.sessionId().equals(session)
                    && valid(stored,rs.getBytes("seal"),user)) result.put(stored.id(),stored);
            },session,UUID.fromString(user.getId()),user.getSubject());
        return result;
    }

    @PostMapping("/api/actions/{id}/confirm")
    @Transactional
    public Map<String,String> confirm(@AuthenticationPrincipal Jwt user,@PathVariable UUID id,
                                      @RequestBody Proposal proposed) {
        // Sérialiser deux confirmations concurrentes et la fermeture des actions.
        var rows=db.queryForList("""
            select a.body,a.seal,a.used_at,a.expires_at,s.actions_locked
            from pending_actions a join sessions s on s.id=a.session_id
            where a.id=? and s.id=? and s.account_id=? and a.account_id=s.account_id and s.login_id=?
              and s.touched>now()-interval '30 minutes' for update of s,a
            """,id,proposed.sessionId(),user.getSubject(),UUID.fromString(user.getId()));
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Action introuvable");
        var row=rows.getFirst();
        Proposal stored=json.readValue((String)row.get("body"),Proposal.class);
        if (row.get("used_at")!=null || Boolean.TRUE.equals(row.get("actions_locked")) ||
            !id.equals(stored.id()) || !stored.equals(proposed) ||
            !stored.expiresAt().equals(((Timestamp)row.get("expires_at")).toInstant()) ||
            !valid(stored,(byte[])row.get("seal"),user))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Confirmation invalide, expirée ou déjà utilisée");
        check(db.update("""
            update pending_actions set used_at=clock_timestamp()
            where id=? and used_at is null and expires_at>clock_timestamp()
            """,id)==1);
        var command=new Operations.Command(stored.name(),stored.parameters());
        String receipt=operations.execute(user.getSubject(),user.getClaimAsString("role"),command);
        db.update("update sessions set touched=now() where id=?",stored.sessionId());
        db.update("update turns set answer=? where action_id=?",receipt,id);
        db.update("insert into audit(actor,event) values (?,?)",user.getSubject(),"Confirmation "+command.name());
        return Map.of("answer",receipt);
    }
}

package ma.enset.nova;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class Catalog {
    private final JdbcTemplate db;

    Catalog(JdbcTemplate db) { this.db=db; }

    @GetMapping("/catalog")
    List<Map<String,Object>> products(@AuthenticationPrincipal Jwt user) {
        Policy.check(Policy.allows(user.getClaimAsString("role"),"catalogue"));
        return db.queryForList("""
            select p.id,p.name,p.price,p.stock,a.name as seller
            from products p join accounts a on a.id=p.seller and a.role='VENDEUR'
            order by p.id
            """);
    }
}

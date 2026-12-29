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

    record Favorite(String product,Boolean saved) {}

    @GetMapping("/favorites")
    List<String> favorites(@AuthenticationPrincipal Jwt user) {
        Policy.check("CLIENT".equals(user.getClaimAsString("role")));
        return db.queryForList("select product from favorites where buyer=? order by product",String.class,user.getSubject());
    }

    @PostMapping("/favorites")
    List<String> toggle(@AuthenticationPrincipal Jwt user,@RequestBody Favorite favorite) {
        Policy.check("CLIENT".equals(user.getClaimAsString("role")) && favorite.saved()!=null);
        String id=Cart.field(favorite.product(),64);
        if(favorite.saved())
            db.update("insert into favorites select ?,id from products where id=? on conflict do nothing",user.getSubject(),id);
        else db.update("delete from favorites where buyer=? and product=?",user.getSubject(),id);
        return favorites(user);
    }

    @GetMapping("/dashboard")
    Map<String,Object> dashboard(@AuthenticationPrincipal Jwt user) {
        Policy.check("ADMIN".equals(user.getClaimAsString("role")));
        var totals=db.queryForMap("""
            select coalesce(sum(amount-refunded),0) as revenue,
              count(distinct coalesce(purchase_id::text,id)) as orders,
              count(distinct coalesce(purchase_id::text,id)) filter(where status<>'Livrée') as active
            from orders
            """);
        totals.put("low",db.queryForList("""
            select p.id,p.name,a.name as seller,p.stock from products p join accounts a on p.seller=a.id
            where p.stock<5 order by p.stock,p.id
            """));
        return totals;
    }
}

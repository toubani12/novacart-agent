package ma.enset.nova;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import static ma.enset.nova.Policy.check;

@RestController
@RequestMapping("/api/seller")
class Seller {
    private final JdbcTemplate db;
    private final Operations operations;

    Seller(JdbcTemplate db, Operations operations) {
        this.db=db;
        this.operations=operations;
    }

    record Edit(String id,String price,Object stock) {}
    record Shipment(String id,String status) {}

    private String seller(Jwt user) {
        check("VENDEUR".equals(user.getClaimAsString("role")));
        return user.getSubject();
    }

    @GetMapping("/products")
    List<Map<String,Object>> products(@AuthenticationPrincipal Jwt user) {
        return db.queryForList("""
            select p.id,p.name,p.price,p.stock,a.name as seller
            from products p join accounts a on p.seller=a.id where p.seller=? order by p.id
            """,seller(user));
    }

    @PostMapping("/products")
    @Transactional
    void edit(@AuthenticationPrincipal Jwt user,@RequestBody Edit edit) {
        String account=seller(user), id=Cart.field(edit.id(),64);
        check(edit.price()!=null || edit.stock()!=null);
        if(edit.price()!=null)
            operations.execute(account,user.getClaimAsString("role"),new Operations.Command("modifierPrix",
                Map.of("produit",id,"prix",Cart.field(edit.price(),13))));
        if(edit.stock()!=null){
            check(edit.stock() instanceof Integer n && n>=0 && n<=999999);
            check(db.update("update products set stock=? where id=? and seller=?",edit.stock(),id,account)==1);
        }
    }

    @GetMapping("/sales")
    List<Map<String,Object>> sales(@AuthenticationPrincipal Jwt user) {
        return db.queryForList("""
            select o.id,o.product,p.name,o.amount,o.quantity,o.status,o.ordered_on,
              coalesce(o.purchase_id::text,o.id) as reference
            from orders o join products p on p.id=o.product
            left join purchases b on b.id=o.purchase_id
            where p.seller=? order by o.ordered_on desc,b.created_at desc nulls last,o.id
            """,seller(user));
    }

    @PostMapping("/ship")
    void ship(@AuthenticationPrincipal Jwt user,@RequestBody Shipment request) {
        String account=seller(user);
        String from=switch(Cart.field(request.status(),20)){
            case "En transit" -> "En préparation";
            case "Livrée" -> "En transit";
            default -> throw new Policy.Denied();
        };
        check(db.update("""
            update orders o set status=? from products p
            where o.id=? and o.status=? and p.id=o.product and p.seller=?
            """,request.status(),Cart.field(request.id(),64),from,account)==1);
    }
}

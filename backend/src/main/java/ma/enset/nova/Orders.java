package ma.enset.nova;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import static ma.enset.nova.Policy.check;

@RestController
@RequestMapping("/api/orders")
class Orders {
    private final JdbcTemplate db;
    private final Operations operations;

    Orders(JdbcTemplate db,Operations operations) {
        this.db=db;
        this.operations=operations;
    }

    record Reference(String id) {}
    record ReturnRequest(String id,String reason) {}

    @GetMapping
    List<Map<String,Object>> list(@AuthenticationPrincipal Jwt user) {
        check("CLIENT".equals(user.getClaimAsString("role")));
        return db.queryForList("""
            select coalesce(b.id::text,o.id) as reference,sum(o.quantity) as items,
              sum(o.amount)+coalesce(b.shipping,0) as total,max(o.ordered_on) as day,
              string_agg(p.name,', ' order by p.id) as names,
              case when bool_and(o.status='Livrée') then 'Livrée'
                when bool_or(o.status='En préparation') then 'En préparation'
                else 'En transit' end as status
            from orders o join products p on p.id=o.product
            left join purchases b on b.id=o.purchase_id and b.buyer=o.buyer
            where o.buyer=?
            group by coalesce(b.id::text,o.id),b.shipping
            order by max(o.ordered_on) desc,max(b.created_at) desc nulls last
            """,user.getSubject());
    }

    @PostMapping("/detail")
    List<Map<String,Object>> detail(@AuthenticationPrincipal Jwt user,@RequestBody Reference reference) {
        check("CLIENT".equals(user.getClaimAsString("role")));
        var result=db.queryForList("""
            select b.recipient,b.street,b.city,b.slot,b.shipping,o.id,coalesce(b.id::text,o.id) as reference,
              o.product,p.name,a.name as seller,o.quantity,o.amount,o.status,o.refunded,o.ordered_on,r.reason,
              sum(o.amount) over ()+coalesce(b.shipping,0) as total
            from orders o join products p on o.product=p.id join accounts a on a.id=p.seller
            left join returns r on r.order_id=o.id
            left join purchases b on b.id=o.purchase_id and b.buyer=o.buyer
            where o.buyer=? and coalesce(b.id::text,o.id)=? order by p.id
            """,user.getSubject(),Cart.field(reference.id(),64));
        check(!result.isEmpty());
        return result;
    }

    @PostMapping("/return")
    Map<String,String> requestReturn(@AuthenticationPrincipal Jwt user,@RequestBody ReturnRequest request) {
        String result=operations.execute(user.getSubject(),user.getClaimAsString("role"),
            new Operations.Command("demanderRetour",Map.of(
                "commande",Cart.field(request.id(),64),"motif",Cart.field(request.reason(),300))));
        return Map.of("message",result);
    }
}

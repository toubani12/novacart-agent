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

    Orders(JdbcTemplate db) { this.db=db; }

    record Reference(String id) {}

    private static final String LINES="""
        select o.id,coalesce(o.purchase_id::text,o.id) as reference,o.product,p.name,a.name as seller,
          o.quantity,o.amount,o.status,o.refunded,o.ordered_on, r.reason
        from orders o join products p on o.product=p.id join accounts a on a.id=p.seller
        left join returns r on r.order_id=o.id
        left join purchases b on b.id=o.purchase_id and b.buyer=o.buyer
        where o.buyer=?
        """;

    @PostMapping("/detail")
    List<Map<String,Object>> detail(@AuthenticationPrincipal Jwt user,@RequestBody Reference reference) {
        check("CLIENT".equals(user.getClaimAsString("role")));
        var result=db.queryForList(LINES.replace("select o.id,","select b.recipient,b.street,b.city,b.slot,b.shipping,o.id,")
            +" and coalesce(o.purchase_id::text,o.id)=? order by o.id",user.getSubject(),Cart.field(reference.id(),64));
        check(!result.isEmpty());
        return result;
    }
}

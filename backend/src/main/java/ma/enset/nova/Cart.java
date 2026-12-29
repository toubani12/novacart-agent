package ma.enset.nova;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static ma.enset.nova.Policy.check;

@RestController
@RequestMapping("/api")
@Transactional
class Cart {
    private final JdbcTemplate db;

    Cart(JdbcTemplate db) { this.db=db; }

    record Line(String product, int quantity, BigDecimal price, int stock, BigDecimal amount) {}
    record Basket(UUID revision, List<Line> lines, BigDecimal subtotal, BigDecimal shipping, BigDecimal total) {}
    @JsonIgnoreProperties({"price","amount","total"})
    record Item(String product, Object quantity) {}
    record Removal(String product) {}
    @JsonIgnoreProperties({"price","amount","total","shipping"})
    record Delivery(String revision, String recipient, String street, String city, String slot) {}

    // Toutes les écritures d’un même panier passent par ce verrou, y compris la validation.
    private String lockCart(Jwt user) {
        check("CLIENT".equals(user.getClaimAsString("role")));
        String buyer=user.getSubject();
        db.update("insert into carts(buyer) values (?) on conflict do nothing",buyer);
        db.queryForObject("select revision from carts where buyer=? for update",UUID.class,buyer);
        return buyer;
    }

    private Basket read(String buyer, boolean checkout) {
        UUID revision=db.queryForObject("select revision from carts where buyer=?",UUID.class,buyer);
        // Ordre de verrouillage identique pour les achats de plusieurs produits en parallèle.
        var lines=db.query("""
            select p.id,c.quantity,p.price,p.stock,p.price*c.quantity as amount
            from cart_items c join products p on p.id=c.product
            where c.buyer=? order by p.id
            """+(checkout?" for update of p":""),
            (r,i)->new Line(r.getString(1),r.getInt(2),r.getBigDecimal(3),r.getInt(4),r.getBigDecimal(5)),buyer);
        var subtotal=lines.stream().map(Line::amount).reduce(BigDecimal.ZERO,BigDecimal::add);
        var shipping=lines.isEmpty()?BigDecimal.ZERO:db.queryForObject("""
            select case when ?>=free_from then 0 else fee end from shipping_rates where service='standard'
            """,BigDecimal.class,subtotal);
        return new Basket(revision,lines,subtotal,shipping,subtotal.add(shipping));
    }

    @GetMapping("/cart")
    Basket cart(@AuthenticationPrincipal Jwt user) {
        return read(lockCart(user),false);
    }

    private void changed(String buyer) {
        db.update("update carts set revision=gen_random_uuid() where buyer=?",buyer);
    }

    static String field(String value, int max) {
        if(value==null || value.isBlank() || value.length()>max || value.chars().anyMatch(Character::isISOControl))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Champ invalide.");
        return value.strip();
    }

    @PostMapping("/cart")
    Basket update(@AuthenticationPrincipal Jwt user, @RequestBody Item item) {
        String buyer=lockCart(user);
        if(!(item.quantity() instanceof Integer quantity) || quantity<1)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Quantité invalide.");
        if(db.update("""
            insert into cart_items(buyer,product,quantity)
            select ?,id,? from products where id=? and stock>=?
            on conflict(buyer,product) do update set quantity=excluded.quantity
            """,buyer,quantity,field(item.product(),64),quantity)!=1)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Stock insuffisant.");
        changed(buyer);
        return read(buyer,false);
    }

    @PostMapping("/cart/remove")
    Basket remove(@AuthenticationPrincipal Jwt user,@RequestBody Removal removal) {
        String buyer=lockCart(user);
        db.update("delete from cart_items where buyer=? and product=?",buyer,field(removal.product(),64));
        changed(buyer);
        return read(buyer,false);
    }

    // Lu comme texte : la conversion JSON vers UUID ignorerait un caractère nul en fin de valeur.
    private static UUID revision(String value) {
        try { return UUID.fromString(field(value,36)); }
        catch(IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Livraison invalide.");
        }
    }

    @PostMapping("/checkout")
    Map<String,UUID> order(@AuthenticationPrincipal Jwt user,@RequestBody Delivery delivery) {
        String buyer=lockCart(user);
        UUID revision=revision(delivery.revision());
        if(!Set.of("Matin","Après-midi").contains(field(delivery.slot(),15)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Livraison invalide.");
        var receipt=Map.of("id",revision);
        // Une nouvelle tentative après une réponse perdue retrouve la commande déjà validée.
        if(Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from purchases where buyer=? and id=?)",
                Boolean.class,buyer,revision))) return receipt;
        var basket=read(buyer,true);
        if(!revision.equals(basket.revision()) || basket.lines().isEmpty())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Le panier a changé. Vérifiez-le avant de commander.");
        db.update("insert into purchases(id,buyer,recipient,street,city,slot,shipping) values (?,?,?,?,?,?,?)",
            revision,buyer,field(delivery.recipient(),100),field(delivery.street(),200),field(delivery.city(),80),
            delivery.slot(),basket.shipping());
        for(var line:basket.lines()) {
            if(line.stock()<line.quantity())
                throw new ResponseStatusException(HttpStatus.CONFLICT,"Stock insuffisant. Vérifiez votre panier.");
            db.update("update products set stock=stock-? where id=?",line.quantity(),line.product());
            db.update("""
                insert into orders(id,buyer,product,amount,status,ordered_on,quantity,purchase_id)
                values (?,?,?,?,'En préparation',current_date,?,?)
                ""","NC-"+UUID.randomUUID(),buyer,line.product(),line.amount(),line.quantity(),revision);
        }
        db.update("delete from cart_items where buyer=?",buyer);
        changed(buyer);
        return receipt;
    }
}

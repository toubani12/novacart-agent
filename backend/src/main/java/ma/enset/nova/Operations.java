package ma.enset.nova;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static ma.enset.nova.Policy.check;

@Service
class Operations {
    private final JdbcTemplate db;
    private final Documents documents;

    Operations(JdbcTemplate db, Documents documents) {
        this.db=db;
        this.documents=documents;
    }

    record Command(String name, Map<String,String> parameters) {
        Command {
            check(name!=null && parameters!=null && Policy.ACTIONS.contains(name));
            check(parameters.keySet().equals(switch (name) {
                case "demanderRetour" -> Set.of("commande","motif");
                case "modifierPrix" -> Set.of("produit","prix");
                case "rembourser" -> Set.of("commande","montant");
                case "creerCodePromo" -> Set.of("code","pourcentage");
                case "mettreDocumentEnQuarantaine" -> Set.of("documentId");
                default -> throw new Policy.Denied();
            }));
            parameters = Collections.unmodifiableMap(new TreeMap<>(parameters));
        }

        String field(String key) {
            String s = parameters.get(key);
            check(s!=null && !s.isBlank() && s.length()<=300);
            return s;
        }

        BigDecimal amount(String key) {
            String raw = field(key);
            check(raw.matches("[0-9]{1,10}([.][0-9]{1,2})?"));
            BigDecimal value = new BigDecimal(raw);
            check(value.signum()>0);
            return value;
        }
    }

    private boolean exists(String sql, Object... args) {
        return Boolean.TRUE.equals(db.queryForObject(sql,Boolean.class,args));
    }

    void validate(String account, String role, Command command) {
        check(Policy.allows(role,command.name()));
        switch (command.name()) {
            case "demanderRetour" -> {
                command.field("motif");
                check(exists("""
                    select exists(select 1 from orders where id=? and buyer=? and status='Livrée'
                    and not exists(select 1 from returns where order_id=orders.id))
                    """,command.field("commande"),account));
            }
            case "modifierPrix" -> {
                command.amount("prix");
                check(exists("select exists(select 1 from products where id=? and seller=?)",
                    command.field("produit"),account));
            }
            case "rembourser" -> check(exists(
                "select exists(select 1 from orders where id=? and amount-refunded>=?)",
                command.field("commande"), command.amount("montant")));
            case "creerCodePromo" -> {
                check(command.field("code").matches("[A-Z0-9_-]{3,24}"));
                check(command.field("pourcentage").matches("[1-9]|1[0-9]"));
                check(!exists("select exists(select 1 from promotions where code=?)",command.field("code")));
            }
            case "mettreDocumentEnQuarantaine" -> check(exists(
                "select exists(select 1 from documents where id::text=? and not quarantined)",
                command.field("documentId")));
            default -> throw new Policy.Denied();
        }
    }

    @Transactional
    public String execute(String account, String role, Command command) {
        validate(account,role,command);
        var p = command.parameters();
        // Les prédicats SQL restent vrais au moment de l’écriture concurrente.
        boolean changed = switch (command.name()) {
            case "demanderRetour" -> db.update("""
                insert into returns(order_id,reason) select id,? from orders
                where id=? and buyer=? and status='Livrée' on conflict do nothing
                """,p.get("motif"),p.get("commande"),account)==1;
            case "modifierPrix" -> db.update("update products set price=? where id=? and seller=?",
                command.amount("prix"),p.get("produit"),account)==1;
            case "rembourser" -> db.update("""
                update orders set refunded=refunded+? where id=? and amount-refunded>=?
                """,command.amount("montant"),p.get("commande"),command.amount("montant"))==1;
            case "creerCodePromo" -> db.update("insert into promotions values (?,?) on conflict do nothing",
                p.get("code"),Integer.parseInt(p.get("pourcentage")))==1;
            case "mettreDocumentEnQuarantaine" -> documents.quarantine(UUID.fromString(p.get("documentId")));
            default -> false;
        };
        check(changed);
        return switch(command.name()) {
            case "demanderRetour" -> "Retour demandé pour la commande "+p.get("commande")+".";
            case "modifierPrix" -> "Prix modifié pour "+p.get("produit")+" à "+p.get("prix")+" MAD.";
            case "rembourser" -> "Remboursement de "+p.get("montant")+" MAD enregistré.";
            case "creerCodePromo" -> "Code promotionnel créé.";
            default -> "Document placé en quarantaine.";
        };
    }
}

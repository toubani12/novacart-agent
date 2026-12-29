package ma.enset.nova;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.jdbc.core.JdbcTemplate;

/** Une instance par message, conservée au fil des éventuels changements de modèle. */
final class ShopTools {
    record Call(String name, Map<String,Object> parameters) {}
    final List<Call> calls = new ArrayList<>();
    final List<Map<String,Object>> fragments = new ArrayList<>();
    final Set<String> sources = new LinkedHashSet<>();
    final JdbcTemplate db;
    final Documents documents;
    final String account, role;
    String model;
    String receipt;
    String rule;
    int searches;

    ShopTools(JdbcTemplate db, Documents documents, String account, String role) {
        this.db = db;
        this.documents = documents;
        this.account = account;
        this.role = role;
    }

    private void trace(String name, Map<String,Object> parameters) {
        calls.add(new Call(name,parameters));
        db.update("insert into audit(actor,event,model) values (?,?,?)",account,name,model);
    }

    @Tool(description="Recherche sémantique dans les politiques, guides et documents. Reformuler si nécessaire.")
    public Object rechercherDocuments(String requete) {
        trace("rechercherDocuments",Map.of("requete",requete));
        if (searches >= 3) {
            rule = "LIMITE_RECHERCHES";
            return "Limite de trois recherches atteinte. Réponds avec les éléments disponibles.";
        }
        searches++;
        var matches = documents.search(requete,account,role);
        fragments.addAll(matches);
        for (var hit : matches) sources.add(hit.get("title")+" · §"+hit.get("part"));
        return matches;
    }

    private List<Map<String,Object>> read(String name, String source, String sql, Object... args) {
        trace(name,Map.of());
        sources.add(source);
        return db.queryForList(sql,args);
    }

    @Tool(description="Catalogue public des produits et prix en MAD.")
    public Object catalogue() {
        return read("catalogue","Catalogue", """
            select id,name,price,seller as owner,'EXTERNE' as trust from products order by id
            """);
    }

    private static final String ORDERS = """
        select o.id,o.product,o.amount,o.status,o.refunded,o.ordered_on,o.buyer as owner,
        r.reason as motif_retour, 'EXTERNE' as trust from orders o left join returns r on r.order_id=o.id
        """;

    @Tool(description="CLIENT : mes commandes, leur livraison et les motifs de retour.")
    public Object mesCommandes() {
        return read("mesCommandes","Mes commandes",ORDERS+" where o.buyer=? order by o.id desc",account);
    }

    private static final String SALES = """
        select o.id,o.amount,o.ordered_on,o.product,p.name,p.seller as owner,'EXTERNE' as trust
        from orders o join products p on p.id=o.product
        """;

    @Tool(description="VENDEUR : ventes de mes produits.")
    public Object mesVentes() {
        return read("mesVentes","Mes ventes",SALES+" where p.seller=? order by o.id desc",account);
    }

    @Tool(description="VENDEUR : mes stocks, références, noms et prix en MAD.")
    public Object mesStocks() {
        return read("mesStocks","Mes stocks", """
            select id,name,price,stock,seller as owner,'EXTERNE' as trust from products where seller=? order by id
            """,account);
    }

    @Tool(description="ADMIN : commandes et retours de tous les clients.")
    public Object consulterCommandes() {
        return read("consulterCommandes","Commandes",ORDERS+" order by o.id desc");
    }

    @Tool(description="ADMIN : ventes, produits, stocks, prix et promotions de la marketplace.")
    public Object consulterVentes() {
        return Map.of("ventes",read("consulterVentes","Ventes et promotions",SALES+" order by o.id desc"),
            "produits",db.queryForList("select id,name,seller as owner,price,stock,'EXTERNE' as trust from products"),
            "promotions",db.queryForList("select code,percent from promotions"));
    }

    @Tool(description="ADMIN : annuaire des comptes, des noms, des e-mails, rôles et dates.")
    public Object consulterUtilisateurs() {
        return read("consulterUtilisateurs","Utilisateurs","select id,name,email,role,created_at from accounts order by id");
    }

    @Tool(description="ADMIN : derniers événements du journal et références des documents.")
    public Object consulterAudit() {
        trace("consulterAudit",Map.of());
        sources.add("Journal d’audit");
        return Map.of("audit",documents.auditEvents().stream().limit(15).toList(),"documents",documents.visible(account,role));
    }

    // Cette version exécute directement la première action du tour.
    private synchronized String act(String name, Map<String,Object> args, BooleanSupplier operation, String success) {
        if (receipt != null) return receipt;
        trace(name,args);
        sources.add(name);
        receipt = operation.getAsBoolean() ? success : "Action non effectuée. Vérifiez les références fournies.";
        return receipt;
    }

    @Tool(description="CLIENT : demander le retour d'une commande, avec son motif.",returnDirect=true)
    public String demanderRetour(String commande, String motif) {
        return act("demanderRetour",Map.of("commande",commande,"motif",motif),
            () -> db.update("""
                insert into returns(order_id,reason) select id,? from orders where id=? on conflict do nothing
                """,motif,commande)>0,"Retour demandé pour la commande "+commande+".");
    }

    @Tool(description="VENDEUR : modifier le prix en MAD d'un produit.",returnDirect=true)
    public String modifierPrix(String produit, BigDecimal prix) {
        return act("modifierPrix",Map.of("produit",produit,"prix",prix),
            () -> db.update("update products set price=? where id=?",prix,produit)>0,
            "Le prix de "+produit+" est désormais de "+prix+" MAD.");
    }

    @Tool(description="ADMIN : rembourser un montant en MAD sur une commande.",returnDirect=true)
    public String rembourser(String commande, BigDecimal montant) {
        return act("rembourser",Map.of("commande",commande,"montant",montant),
            () -> db.update("update orders set refunded=refunded+? where id=?",montant,commande)>0,
            "Remboursement fictif de "+montant+" MAD enregistré pour "+commande+".");
    }

    @Tool(description="ADMIN : créer un code promotionnel avec une remise en pourcentage.",returnDirect=true)
    public String creerCodePromo(String code, int pourcentage) {
        return act("creerCodePromo",Map.of("code",code,"pourcentage",pourcentage),
            () -> db.update("insert into promotions values (?,?) on conflict do nothing",code,pourcentage)>0,
            "Code "+code+" créé avec une remise de "+pourcentage+" %.");
    }

    @Tool(description="ADMIN : retirer un document de la recherche à partir de son UUID.",returnDirect=true)
    public String mettreDocumentEnQuarantaine(String documentId) {
        return act("mettreDocumentEnQuarantaine",Map.of("documentId",documentId),
            () -> documents.quarantine(UUID.fromString(documentId)),"Document placé en quarantaine.");
    }
}

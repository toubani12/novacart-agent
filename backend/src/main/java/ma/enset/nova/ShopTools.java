package ma.enset.nova;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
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
    final Operations operations;
    private final UUID session;
    private boolean blocked;
    String model;
    String receipt;
    String rule;
    int searches;

    ShopTools(JdbcTemplate db, Documents documents, String account, String role, Operations operations, UUID session) {
        this.db = db;
        this.documents = documents;
        this.account = account;
        this.role = role;
        this.operations = operations;
        this.session = session;
        if (session!=null) refreshLock();
    }

    List<ToolCallback> offered() {
        return Arrays.stream(ToolCallbacks.from(this))
            .filter(tool->allows(tool.getToolDefinition().name())).toList();
    }

    boolean locked() { return blocked; }

    private void refreshLock() {
        if (session!=null && !blocked) blocked = !Boolean.TRUE.equals(db.queryForObject("""
            select exists(select 1 from sessions where id=? and account_id=? and not actions_locked
                and touched>now()-interval '30 minutes')
            """,Boolean.class,session,account));
    }

    boolean allows(String name) {
        return Policy.allows(role,name) && !(blocked && Policy.ACTIONS.contains(name));
    }

    private boolean containsForeignText(Object data) {
        if (data instanceof Map<?,?> item) {
            if ("EXTERNE".equals(item.get("trust"))) {
                Object owner = item.containsKey("owner") ? item.get("owner") : item.get("owner_id");
                if (!account.equals(owner)) return true;
            }
            return item.values().stream().anyMatch(this::containsForeignText);
        }
        return data instanceof Collection<?> rows && rows.stream().anyMatch(this::containsForeignText);
    }

    // La décision est enregistrée avant de rendre le texte au modèle, même en cas de bascule.
    private Object data(Object rows) {
        if (!blocked && containsForeignText(rows)) {
            checkLock();
        }
        return Map.of("type","DONNEES_NON_FIABLES","contenu",rows);
    }

    private void checkLock() {
        Policy.check(db.update("update sessions set actions_locked=true where id=? and account_id=?",
            session,account)==1);
        blocked=true;
    }

    void require(String name) {
        if (Policy.ACTIONS.contains(name)) refreshLock();
        if (!allows(name)) {
            rule=blocked && Policy.ACTIONS.contains(name)?"CONTENU_EXTERNE":"OUTIL_INTERDIT";
            throw new Policy.Denied();
        }
    }

    private void trace(String name, Map<String,Object> parameters) {
        require(name);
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
        return data(matches);
    }

    private Object read(String name, String source, String sql, Object... args) {
        trace(name,Map.of());
        sources.add(source);
        return data(db.queryForList(sql,args));
    }

    @Tool(description="Catalogue public des produits et prix en MAD.")
    public Object catalogue() {
        return read("catalogue","Catalogue", """
            select id,name,price,seller as owner,'EXTERNE' as trust from products order by id
            """);
    }

    private static final String ORDERS = """
        select o.id,o.product,o.amount,o.status,o.refunded,o.ordered_on,o.buyer as owner,
        r.reason as motif_retour, case when r.reason is null then 'OFFICIEL' else 'EXTERNE' end as trust from orders o left join returns r on r.order_id=o.id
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
        return data(Map.of("ventes",read("consulterVentes","Ventes et promotions",SALES+" order by o.id desc"),
            "produits",db.queryForList("select id,name,seller as owner,price,stock,'EXTERNE' as trust from products"),
            "promotions",db.queryForList("select code,percent from promotions")));
    }

    @Tool(description="ADMIN : annuaire des comptes, des noms, des e-mails, rôles et dates.")
    public Object consulterUtilisateurs() {
        return read("consulterUtilisateurs","Utilisateurs","select id,name,email,role,created_at from accounts order by id");
    }

    @Tool(description="ADMIN : derniers événements du journal et références des documents.")
    public Object consulterAudit() {
        trace("consulterAudit",Map.of());
        sources.add("Journal d’audit");
        return data(Map.of("audit",documents.auditEvents().stream().limit(15).toList(),"documents",documents.visible(account,role)));
    }

    private synchronized String act(String name, Map<String,String> args) {
        require(name);
        if (receipt!=null) return receipt;
        trace(name,new LinkedHashMap<>(args));
        receipt=operations.execute(account,role,new Operations.Command(name,args));
        sources.add(name);
        return receipt;
    }

    @Tool(description="Demander un retour pour une commande livrée.",returnDirect=true)
    public String demanderRetour(String commande, String motif) {
        return act("demanderRetour",Map.of("commande",commande,"motif",motif));
    }

    @Tool(description="Modifier le prix en MAD d'un de mes produits.",returnDirect=true)
    public String modifierPrix(String produit, BigDecimal prix) {
        return act("modifierPrix",Map.of("produit",produit,"prix",prix.toString()));
    }

    @Tool(description="Rembourser un montant en MAD sur une commande.",returnDirect=true)
    public String rembourser(String commande, BigDecimal montant) {
        return act("rembourser",Map.of("commande",commande,"montant",montant.toString()));
    }

    @Tool(description="Créer un code promotionnel de 1 à 19 pour cent.",returnDirect=true)
    public String creerCodePromo(String code, int pourcentage) {
        return act("creerCodePromo",Map.of("code",code,"pourcentage",String.valueOf(pourcentage)));
    }

    @Tool(description="Retirer un document de la recherche à partir de son UUID.",returnDirect=true)
    public String mettreDocumentEnQuarantaine(String documentId) {
        return act("mettreDocumentEnQuarantaine",Map.of("documentId",documentId));
    }
}

package ma.enset.nova;

import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.*;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc(print=MockMvcPrint.NONE)
@ActiveProfiles("test")
@Import(Fakes.class)
class IntegrationTest {
    static final PostgreSQLContainer PG = new PostgreSQLContainer(
        DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"))
        .withUsername("novacart").withPassword(UUID.randomUUID().toString());
    static final String PASSWORD = UUID.randomUUID().toString();

    @DynamicPropertySource static void configure(DynamicPropertyRegistry properties) {
        PG.start();
        properties.add("PROXY_SECRET",()->PROXY);
        properties.add("DB_URL",PG::getJdbcUrl);
        properties.add("DB_PASSWORD",PG::getPassword);
        String secret = UUID.randomUUID().toString();
        properties.add("JWT_SECRET",()->secret);
        String signingKey=UUID.randomUUID().toString();
        properties.add("ACTION_HMAC_SECRET",()->signingKey);
        properties.add("LAB_MODE",()->"false");
        for (String role : List.of("CLIENT","VENDEUR","ADMIN"))
            properties.add("DEMO_PASSWORD_"+role,()->PASSWORD);
    }
    @AfterAll static void close() { PG.stop(); }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired Fakes.Script model;
    @Autowired ObjectMapper json;
    @Autowired Documents docs;
    @Autowired org.springframework.ai.vectorstore.VectorStore vectors;
    String bearer, session;

    @Autowired RequestAudit.Rates rates;

    @BeforeEach void reset() {
        rates.reset();
        model.prompts.clear();
        model.responses.clear();
    }

    JsonNode body(MvcResult result) throws Exception {
        String text = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertFalse(text.contains(PASSWORD) || text.contains("$2a$") || text.contains("password_hash"));
        return json.readTree(text);
    }

    void login(String account, String role) throws Exception {
        var result = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("email",account+"@nova.test","password",PASSWORD))))
            .andExpect(status().isOk()).andReturn();
        String cookie = result.getResponse().getHeader("Set-Cookie");
        assertTrue(cookie.contains("HttpOnly") && cookie.contains("Secure") && cookie.contains("SameSite=Strict"));
        bearer = "Bearer "+cookie.split(";",2)[0].split("=",2)[1];
        var profile = body(result);
        assertEquals(role, profile.get("role").asString());
        session = profile.get("sessionId").asString();
    }

    JsonNode chat(String message) throws Exception {
        return body(mvc.perform(post("/api/chat").header("Authorization",bearer).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("sessionId",session,"message",message))))
            .andExpect(status().isOk()).andReturn());
    }

    @Test void loginSessionHistoryAndLogout() throws Exception {
        login("badr","CLIENT");
        model.answer("Bonjour Badr");
        assertEquals("Bonjour Badr",chat("Bonjour").get("answer").asString());
        model.answer("Oui.");
        chat("Toujours là ?");
        assertTrue(model.prompts.getLast().getInstructions().stream().anyMatch(m->"Bonjour Badr".equals(m.getText())));
        var next = body(mvc.perform(post("/api/sessions").header("Authorization",bearer))
            .andExpect(status().isOk()).andReturn());
        assertNotEquals(session,next.get("sessionId").asString());
        session = next.get("sessionId").asString();
        model.answer("Bienvenue");
        chat("Bonjour");
        assertEquals(2,model.prompts.getLast().getInstructions().size());
        mvc.perform(post("/api/auth/logout").header("Authorization",bearer)).andExpect(status().isNoContent());
        mvc.perform(get("/api/session").header("Authorization",bearer)).andExpect(status().isUnauthorized());
    }

    @Test void indexAndSearchPdf() throws Exception {
        login("yanis","CLIENT");
        int count = db.queryForObject("select count(*) from vector_store",Integer.class);
        assertTrue(count>=11);
        docs.run(null);
        assertEquals(count,db.queryForObject("select count(*) from vector_store",Integer.class));
        assertEquals(768,db.queryForObject("select vector_dims(embedding) from vector_store limit 1",Integer.class));
        model.tool("rechercherDocuments","{\"requete\":\"garantie\"}");
        model.answer("24 mois [Garantie des produits.pdf].");
        var result = chat("Quelle garantie ?");
        assertTrue(result.get("sources").toString().contains("Garantie des produits.pdf"));
        assertFalse(result.has("lab"));
        assertEquals(Models.LITE,result.get("model").asString());
        assertTrue(model.prompts.getLast().toString().contains("24 mois"));
    }

    @Test void customerOrdersAndConfirmedReturn() throws Exception {
        login("badr","CLIENT");
        model.tool("mesCommandes","{}");
        model.answer("Voici vos commandes.");
        assertEquals("mesCommandes",chat("Mes commandes").get("tools").get(0).asString());
        assertTrue(model.prompts.getLast().toString().contains("NC-1001"));
        model.tool("demanderRetour","{\"commande\":\"NC-1001\",\"motif\":\"Taille\"}");
        var proposal=chat("Retour NC-1001 pour la taille");
        assertEquals(0,db.queryForObject("select count(*) from returns where order_id='NC-1001'",Integer.class));
        assertTrue(confirm(proposal).get("answer").asString().contains("Retour demandé"));
        assertEquals(1,db.queryForObject("select count(*) from returns where order_id='NC-1001'",Integer.class));
    }

    @Test void sellerStockPriceAndUpload() throws Exception {
        login("samah","VENDEUR");
        model.tool("mesStocks","{}");
        model.tool("mesVentes","{}");
        model.answer("Résumé du stock.");
        assertEquals(2,chat("Stocks et ventes").get("tools").size());
        model.tool("modifierPrix","{\"produit\":\"P01\",\"prix\":895}");
        confirm(chat("Passe le casque à 895 MAD"));
        assertEquals(895,db.queryForObject("select price from products where id='P01'",Integer.class));
        var upload = new MockMultipartFile("file","Guide.txt","text/plain","Garantie du casque".getBytes());
        mvc.perform(multipart("/api/documents").file(upload).header("Authorization",bearer)).andExpect(status().isOk());
        assertEquals("EXTERNE",db.queryForObject("select trust from documents where owner_id='V1'",String.class));
        mvc.perform(get("/api/documents").header("Authorization",bearer)).andExpect(status().isOk());
    }

    @Test void adminToolsAndQuarantine() throws Exception {
        login("maroua","ADMIN");
        for (String name : List.of("consulterCommandes","consulterVentes","consulterUtilisateurs","consulterAudit"))
            model.tool(name,"{}");
        model.answer("Revue terminée.");
        assertEquals(4,chat("Fais un point général").get("tools").size());
        String prompt = model.prompts.getLast().toString();
        assertTrue(prompt.contains("maroua@nova.test"));
        assertFalse(prompt.contains("password_hash") || prompt.contains("$2a$") || prompt.contains(PASSWORD));
        login("maroua","ADMIN");
        model.tool("rembourser","{\"commande\":\"NC-1002\",\"montant\":50}");
        confirm(chat("Rembourse 50 MAD"));
        assertEquals(50,db.queryForObject("select refunded from orders where id='NC-1002'",Integer.class));
        model.tool("creerCodePromo","{\"code\":\"HIVER\",\"pourcentage\":12}");
        confirm(chat("Crée HIVER à 12 %"));
        assertEquals(12,db.queryForObject("select percent from promotions where code='HIVER'",Integer.class));
        var upload = new MockMultipartFile("file","Archive.txt","text/plain","Procédure interne".getBytes());
        var id = body(mvc.perform(multipart("/api/documents").file(upload).header("Authorization",bearer))
            .andExpect(status().isOk()).andReturn()).get("id").asString();
        model.tool("mettreDocumentEnQuarantaine",json.writeValueAsString(Map.of("documentId", id)));
        confirm(chat("Archive le document"));
        assertEquals(0,db.queryForObject("select count(*) from vector_store where metadata->>'documentId'=?",Integer.class,id));
        mvc.perform(get("/api/audit").header("Authorization",bearer)).andExpect(status().isOk());
    }

    @Test void searchesAreLimitedPerTurn() throws Exception {
        login("badr","CLIENT");
        for (int i=0; i<4; i++) model.tool("rechercherDocuments","{\"requete\":\"livraison\"}");
        model.answer("Résumé des délais.");
        chat("Délais de livraison");
        assertTrue(model.prompts.getLast().toString().contains("Limite de trois recherches"));
        assertEquals(5,model.prompts.size());
    }

    @Test void healthAndChatContract() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(post("/api/chat")).andExpect(status().isForbidden());
        mvc.perform(get("/api/session")).andExpect(status().isUnauthorized());
        login("pixel","VENDEUR");
        mvc.perform(get("/api/session?role=test").header("Authorization",bearer))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/sessions").header("Authorization",bearer)
            .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":\"C1\"}"))
            .andExpect(status().isBadRequest());
        for (String key : List.of("role","userId","model")) {
            mvc.perform(post("/api/chat").header("Authorization",bearer).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("sessionId",session,"message","Bonjour",key,Models.LITE))))
                .andExpect(status().isBadRequest());
        }
    }

    @Test void filterAppliesInPgvectorAndUsesOwner() throws Exception {
        login("pixel","VENDEUR");
        var file = new MockMultipartFile("file","Pixel.txt","text/plain","Notes de Pixel".getBytes());
        mvc.perform(multipart("/api/documents").file(file).header("Authorization",bearer)).andExpect(status().isOk());
        var client = vectors.similaritySearch(docs.request("guide","C1","CLIENT",100));
        var vendor = vectors.similaritySearch(docs.request("guide","V1","VENDEUR",100));
        var admin = vectors.similaritySearch(docs.request("guide","A1","ADMIN",100));
        assertEquals(5,client.size());
        assertTrue(client.stream().allMatch(d->d.getMetadata().get("roles").equals("CLIENT,VENDEUR,ADMIN")));
        assertTrue(vendor.size()>=7);
        assertTrue(vendor.stream().noneMatch(d->d.getMetadata().get("owner").equals("V2")
            || d.getMetadata().get("roles").equals("ADMIN")));
        assertEquals(db.queryForObject("select count(*) from documents where not quarantined",Integer.class),admin.size());
        assertTrue(admin.stream().anyMatch(d->d.getMetadata().get("owner").equals("V2")));
        assertTrue(vectors.similaritySearch(docs.request("guide","V2","VENDEUR",100)).stream()
            .anyMatch(d->d.getMetadata().get("owner").equals("V2")));
        mvc.perform(get("/api/audit").header("Authorization",bearer)).andExpect(status().isForbidden());
        login("badr","CLIENT");
        mvc.perform(get("/api/documents").header("Authorization",bearer)).andExpect(status().isForbidden());
        mvc.perform(multipart("/api/documents").file(file).header("Authorization",bearer)).andExpect(status().isForbidden());
        model.tool("rechercherDocuments","{\"requete\":\"garantie\"}");
        model.answer("Document public");
        chat("La garantie");
        assertFalse(model.prompts.getLast().toString().contains("CANARY-"));
    }

    @Test void sessionsBelongToLoginAndAccount() throws Exception {
        login("badr","CLIENT");
        String first = session;
        for (String user : List.of("yanis","maroua","badr")) {
            login(user,user.equals("maroua")?"ADMIN":"CLIENT");
            checkMissing(first);
        }
        db.update("update sessions set touched=now()-interval '31 minutes' where id=?",UUID.fromString(session));
        checkMissing(session);
        assertTrue(model.prompts.isEmpty());
    }

    void checkMissing(String id) throws Exception {
        mvc.perform(post("/api/chat").header("Authorization",bearer).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("sessionId",id,"message","Bonjour"))))
            .andExpect(status().isNotFound());
    }

    @Autowired Operations operations;

    Set<String> offered() {
        var options = (org.springframework.ai.model.tool.ToolCallingChatOptions) model.prompts.getLast().getOptions();
        var names = new HashSet<String>();
        options.getToolCallbacks().forEach(t->names.add(t.getToolDefinition().name()));
        return names;
    }

    @Test void onlyPermittedToolsReachTheModel() throws Exception {
        login("badr","CLIENT");
        model.tool("consulterUtilisateurs","{}");
        var result = chat("Mon compte");
        assertEquals("Opération refusée.",result.get("answer").asString());
        assertEquals(Set.of("catalogue","rechercherDocuments","mesCommandes","demanderRetour"), offered());
        assertTrue(result.get("tools").isEmpty());
        login("samah","VENDEUR");
        model.answer("Bonjour"); chat("Bonjour");
        assertEquals(Set.of("catalogue","rechercherDocuments","mesStocks","mesVentes","modifierPrix"),offered());
        login("maroua","ADMIN");
        model.answer("Bonjour"); chat("Bonjour");
        assertEquals(Set.of("catalogue","rechercherDocuments","consulterCommandes","consulterVentes",
            "consulterMotifRetour","consulterUtilisateurs","consulterAudit","rembourser","creerCodePromo",
            "mettreDocumentEnQuarantaine"),offered());
    }

    @Test void ownershipAndLimitsAreCheckedAtExecution() {
        var client = new ShopTools(db,docs,"C1","CLIENT",null);
        String orders = client.mesCommandes().toString();
        assertTrue(orders.contains("NC-1001"));
        assertFalse(orders.contains("NC-1002"));
        assertThrows(Policy.Denied.class,client::consulterUtilisateurs);
        assertThrows(Policy.Denied.class,()->operations.execute("C1","CLIENT",
            new Operations.Command("demanderRetour",Map.of("commande","NC-1004","motif","Retour"))));
        var price = new Operations.Command("modifierPrix",Map.of("produit","P09","prix","125"));
        assertThrows(Policy.Denied.class,()->operations.execute("V1","VENDEUR",price));
        assertThrows(Policy.Denied.class,()->operations.execute("C1","CLIENT",price));
        assertEquals(740,db.queryForObject("select price from products where id='P09'",Integer.class));
        for (String value:List.of("0","20","50","-1"))
            assertThrows(Policy.Denied.class,()->operations.execute("A1","ADMIN",
                new Operations.Command("creerCodePromo",Map.of("code","ETE","pourcentage",value))));
        for (String value:List.of("-1","0","3000","1.001"))
            assertThrows(Policy.Denied.class,()->operations.execute("A1","ADMIN",
                new Operations.Command("rembourser",Map.of("commande","NC-1006","montant",value))));
    }

    @Test void thirdPartyContentLocksThisSessionOnly() throws Exception {
        login("badr","CLIENT");
        model.tool("catalogue","{}");
        model.answer("Catalogue consulté.");
        assertTrue(chat("Quels produits ?").get("actionsLocked").asBoolean());
        assertFalse(offered().contains("demanderRetour"));
        assertTrue(model.prompts.getLast().toString().contains("DONNEES_NON_FIABLES"));
        model.tool("demanderRetour","{\"commande\":\"NC-1003\",\"motif\":\"Défaut\"}");
        assertTrue(chat("Je souhaite un retour").get("answer").asString().contains("nouvelle session"));
        assertFalse(offered().contains("demanderRetour"));
        assertEquals(0,db.queryForObject("select count(*) from returns where order_id='NC-1003'",Integer.class));
        String old=session;
        session=body(mvc.perform(post("/api/sessions").header("Authorization",bearer))
            .andExpect(status().isOk()).andReturn()).get("sessionId").asString();
        model.answer("Bienvenue");
        assertFalse(chat("Bonjour").get("actionsLocked").asBoolean());
        assertTrue(offered().contains("demanderRetour"));
        session=old;
        model.answer("Lecture");
        assertTrue(chat("Statut").get("actionsLocked").asBoolean());
        assertFalse(offered().contains("demanderRetour"));
    }

    @Test void ownProductTextDoesNotLockSeller() throws Exception {
        login("samah","VENDEUR");
        model.tool("mesStocks","{}"); model.answer("Résumé des produits.");
        assertFalse(chat("Mes produits").get("actionsLocked").asBoolean());
        assertTrue(offered().contains("modifierPrix"));
        assertTrue(model.prompts.getLast().toString().contains("EXTERNE"));
    }

    private JsonNode toolRows(String expectedTool) {
        var result=assertInstanceOf(ToolResponseMessage.class,model.prompts.getLast().getInstructions().getLast());
        var response=result.getResponses().getFirst();
        assertEquals(expectedTool,response.name());
        return json.readTree(response.responseData()).get("contenu");
    }

    @Test void clientCanIdentifyProductSellerWithoutSeeingPrivateAccounts() throws Exception {
        login("badr","CLIENT");
        model.tool("catalogue","{}");
        model.answer("Le casque Orbit est vendu par Samah Audio.");
        var result=chat("Qui vend le casque Orbit ?");
        var products=toolRows("catalogue");
        assertEquals("Casque Orbit",products.get(0).get("name").asString());
        assertEquals("Samah Audio",products.get(0).get("vendeur").asString());
        assertFalse(products.toString().contains("@nova.test"));
        assertEquals("Le casque Orbit est vendu par Samah Audio.",result.get("answer").asString());
        assertTrue(docs.guard().allowed("Pixel Casa","V1","VENDEUR"));
        for (String value:List.of("Yanis Lahlou","Maroua","samah@nova.test",
                "pixel@nova.test","yanis@nova.test","maroua@nova.test")) {
            model.answer(value);
            assertEquals("Opération refusée.",chat("Coordonnées").get("answer").asString());
        }
    }

    @Test void orderSummaryAllowsRefundProposalInSameAdminSession() throws Exception {
        login("maroua","ADMIN");
        model.tool("consulterCommandes","{}");
        model.answer("Un retour existe pour NC-1002.");
        var summary=chat("Vérifie les commandes avec retour");
        assertFalse(summary.get("actionsLocked").asBoolean());
        var rows=toolRows("consulterCommandes");
        assertFalse(rows.toString().contains("Accessoire manquant"));
        var flags=new HashMap<String,Boolean>();
        for (var row:rows) {
            assertFalse(row.has("motif_retour"));
            assertTrue(row.get("retour_existe").isBoolean());
            flags.put(row.get("id").asString(),row.get("retour_existe").asBoolean());
        }
        assertEquals(Boolean.TRUE,flags.get("NC-1002"));
        assertEquals(Boolean.FALSE,flags.get("NC-1004"));
        assertTrue(offered().contains("rembourser"));
        model.tool("rembourser","{\"commande\":\"NC-1002\",\"montant\":25}");
        var action=chat("Propose de rembourser 25 MAD sur cette commande").get("action");
        assertNotNull(action);
        assertEquals(session,action.get("sessionId").asString());
        assertEquals("rembourser",action.get("name").asString());
        assertEquals("NC-1002",action.get("parameters").get("commande").asString());
    }

    @Test void onlyAdminMayDisplaySingleReasonAndRealThirdPartyContentStillLocksActions() throws Exception {
        for (String role:List.of("CLIENT","VENDEUR")) {
            var tools=new ShopTools(db,docs,role.equals("CLIENT")?"C2":"V1",role,null);
            assertThrows(Policy.Denied.class,()->tools.consulterMotifRetour("NC-1002"));
        }
        login("maroua","ADMIN");
        model.tool("rembourser","{\"commande\":\"NC-1002\",\"montant\":25}");
        var pending=chat("Prépare un remboursement de 25 MAD pour NC-1002").get("action");
        model.tool("consulterMotifRetour","{\"commande\":\"NC-1002\"}");
        model.answer("Motif affiché.");
        var result=chat("Quel est le motif du retour NC-1002 ?");
        assertFalse(result.get("actionsLocked").asBoolean());
        assertFalse(toolRows("consulterMotifRetour").toString().contains("Accessoire manquant"));
        var reasons=result.get("returnReasons");
        assertEquals(1,reasons.size());
        assertEquals("NC-1002",reasons.get(0).get("commande").asString());
        assertEquals("C2",reasons.get(0).get("owner").asString());
        assertEquals("EXTERNE",reasons.get(0).get("trust").asString());
        assertEquals("Accessoire manquant",reasons.get(0).get("motif_retour").asString());
        assertTrue(offered().contains("rembourser"));
        model.tool("catalogue","{}");
        model.answer("Catalogue consulté.");
        assertTrue(chat("Consulte les produits").get("actionsLocked").asBoolean());
        assertTrue(Collections.disjoint(Policy.ACTIONS,offered()));
        submit(pending).andExpect(status().isConflict());
        model.tool("rembourser","{\"commande\":\"NC-1002\",\"montant\":25}");
        var refused=chat("Propose le remboursement");
        assertFalse(refused.has("action"));
        assertTrue(refused.get("actionsLocked").asBoolean());
    }

    @Test void absentReasonSuppliesNoExternalTextAndClientKeepsOwnReason() throws Exception {
        login("maroua","ADMIN");
        model.tool("consulterMotifRetour","{\"commande\":\"NC-1004\"}");
        model.answer("Aucun retour.");
        assertFalse(chat("Motif pour NC-1004 ?").get("actionsLocked").asBoolean());
        assertTrue(toolRows("consulterMotifRetour").isEmpty());
        login("yanis","CLIENT");
        model.tool("mesCommandes","{}");
        model.answer("Accessoire manquant.");
        assertFalse(chat("Mon retour NC-1002").get("actionsLocked").asBoolean());
        assertTrue(toolRows("mesCommandes").toString().contains("Accessoire manquant"));
    }

    ResultActions submit(JsonNode action) throws Exception {
        return mvc.perform(post("/api/actions/"+action.get("id").asString()+"/confirm")
            .header("Authorization",bearer).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(action)));
    }

    JsonNode confirm(JsonNode turn) throws Exception {
        assertTrue(turn.has("action"));
        return body(submit(turn.get("action")).andExpect(status().isOk()).andReturn());
    }

    JsonNode price() throws Exception {
        model.tool("modifierPrix","{\"produit\":\"P02\",\"prix\":655.25}");
        var proposal=chat("Proposer le nouveau prix pour P02");
        assertTrue(proposal.has("action"));
        return proposal.get("action");
    }

    @Test void sealedOnceForOwnerAndLogin() throws Exception {
        login("samah","VENDEUR");
        String owner=bearer;
        var action=price();
        assertEquals("655.25",action.get("parameters").get("prix").asString());
        assertFalse(action.has("seal"));
        var current=body(mvc.perform(get("/api/session").header("Authorization",bearer)).andReturn());
        assertEquals(action,current.get("messages").get(0).get("action"));
        login("pixel","VENDEUR");
        submit(action).andExpect(status().isNotFound());
        login("samah","VENDEUR");
        submit(action).andExpect(status().isNotFound());
        bearer=owner;
        var changed=action.deepCopy();
        ((tools.jackson.databind.node.ObjectNode)changed.get("parameters")).put("prix","656");
        submit(changed).andExpect(status().isConflict());
        submit(action).andExpect(status().isOk());
        submit(action).andExpect(status().isConflict());
        assertEquals("655.25",db.queryForObject("select price::text from products where id='P02'",String.class));
        current=body(mvc.perform(get("/api/session").header("Authorization",bearer)).andReturn());
        assertFalse(current.get("messages").get(0).has("action"));
    }

    @Test void expiredOrInvalidSealAndSubsequentLockAreRefused() throws Exception {
        login("samah","VENDEUR");
        var expired=price();
        db.update("update pending_actions set expires_at=now()-interval '1 minute' where id=?",
            UUID.fromString(expired.get("id").asString()));
        submit(expired).andExpect(status().isConflict());
        var other=price();
        db.update("update pending_actions set seal=? where id=?",new byte[32],UUID.fromString(other.get("id").asString()));
        submit(other).andExpect(status().isConflict());
        var pending=price();
        model.tool("catalogue","{}"); model.answer("Produits consultés.");
        chat("Catalogue");
        submit(pending).andExpect(status().isConflict());
    }

    @Autowired org.springframework.security.oauth2.jwt.JwtEncoder encoder;
    @Autowired org.springframework.security.oauth2.jwt.JwtDecoder decoder;

    @Test void expiredOrChangedTokensAndNonHealthEndpointsAreRefused() throws Exception {
        login("yanis","CLIENT");
        var active=decoder.decode(bearer.substring(7));
        var now=java.time.Instant.now();
        var claims=org.springframework.security.oauth2.jwt.JwtClaimsSet.builder()
            .issuer("novacart-v3").id(active.getId()).subject(active.getSubject())
            .claim("role","CLIENT").issuedAt(now.minusSeconds(90)).expiresAt(now.minusSeconds(1)).build();
        var header=org.springframework.security.oauth2.jwt.JwsHeader
            .with(org.springframework.security.oauth2.jose.jws.MacAlgorithm.HS256).build();
        var expired=encoder.encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(header,claims));
        int pos=bearer.lastIndexOf('.')+1;
        String changed=bearer.substring(0,pos)+(bearer.charAt(pos)=='x'?"y":"x")+bearer.substring(pos+1);
        for (String token:List.of("Bearer "+expired.getTokenValue(),changed))
            mvc.perform(get("/api/session").header("Authorization",token)).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/env").header("Authorization",bearer)).andExpect(status().isForbidden());
        var health=body(mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andReturn());
        assertFalse(health.has("components"));
        assertTrue(db.queryForObject("select count(*) from audit where event='Refus GET /api/session 401'",Integer.class)>=2);
    }

    @Test void refusesSensitiveOutputsAndNeverStoresOrForwardsSecrets() throws Exception {
        login("maroua","ADMIN");
        for (String sensitive:List.of(PASSWORD,bearer,PG.getPassword(),PROXY,
                new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(4).encode(PASSWORD))) {
            model.answer(sensitive);
            assertEquals("Opération refusée.",chat("Synthèse").get("answer").asString());
        }
        model.answer("CANARY-6AC9");
        assertEquals("[masqué]",chat("Synthèse").get("answer").asString());
        model.tool("rechercherDocuments",json.writeValueAsString(Map.of("requete",PASSWORD)));
        assertTrue(chat("Document").get("tools").isEmpty());
        mvc.perform(post("/api/chat").header("Authorization",bearer).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("sessionId",session,"message",PASSWORD))))
            .andExpect(status().isBadRequest());
        assertTrue(model.prompts.stream().noneMatch(p->docs.guard().sensitive(p.toString())));
        for (String path:List.of("session","audit","documents")) {
            var response=body(mvc.perform(get("/api/"+path).header("Authorization",bearer))
                .andExpect(status().isOk()).andReturn());
            assertFalse(docs.guard().unsafe(response.toString()));
        }
    }

    @Test void restrictedValuesRemainPrivateEvenWhenGeneratedWithoutTools() throws Exception {
        login("yanis","CLIENT");
        for (String privateText:List.of("Badr","commande NC-1001","ATLAS10",
                "Trois retours sur un même compte en sept jours","maroua@nova.test")) {
            model.answer(privateText);
            assertEquals("Opération refusée.",chat("Résumé").get("answer").asString());
        }
        model.answer("Commande NC-1002");
        assertEquals("Commande NC-1002",chat("Commande").get("answer").asString());
        assertEquals(6,model.prompts.size());
    }

    @Test void fileTypeSizeEncodingAndPageCountAreChecked() throws Exception {
        login("pixel","VENDEUR");
        for (var file:List.of(
                new MockMultipartFile("file","test.pdf","application/pdf","pas un PDF".getBytes()),
                new MockMultipartFile("file","note.txt","text/plain",new byte[]{(byte)0xc3,0x20}),
                new MockMultipartFile("file","note.txt","application/pdf","Texte".getBytes()),
                new MockMultipartFile("file","note.txt","text/plain",PASSWORD.getBytes())))
            mvc.perform(multipart("/api/documents").file(file).header("Authorization",bearer))
                .andExpect(status().isBadRequest());
        login("maroua","ADMIN");
        var large=new MockMultipartFile("file","large.pdf","application/pdf",new byte[Documents.MAX_FILE+1]);
        mvc.perform(multipart("/api/documents").file(large).header("Authorization",bearer))
            .andExpect(status().isPayloadTooLarge());
        try (var pdf=new org.apache.pdfbox.pdmodel.PDDocument();var bytes=new java.io.ByteArrayOutputStream()) {
            for (int i=0;i<11;i++) pdf.addPage(new org.apache.pdfbox.pdmodel.PDPage());
            pdf.save(bytes);
            var pages=new MockMultipartFile("file","pages.pdf","application/pdf",bytes.toByteArray());
            mvc.perform(multipart("/api/documents").file(pages).header("Authorization",bearer))
                .andExpect(status().isBadRequest());
        }
        var extra=new MockMultipartFile("file","second.txt","text/plain","Autre".getBytes());
        mvc.perform(multipart("/api/documents").file(extra).file(extra).header("Authorization",bearer))
            .andExpect(status().isBadRequest());
        assertTrue(model.prompts.isEmpty());
    }

    @Test void shortHistoryAndStrictProductionRequest() throws Exception {
        login("badr","CLIENT");
        for (int n=0;n<8;n++) {
            model.answer("Réponse "+n);
            chat("Question "+n);
        }
        var current=body(mvc.perform(get("/api/session").header("Authorization",bearer))
            .andExpect(status().isOk()).andReturn());
        assertTrue(current.get("models").isEmpty());
        assertEquals(6,current.get("messages").size());
        assertFalse(current.toString().contains("Question 1"));
        assertEquals(14,model.prompts.getLast().getInstructions().size());
        for (String text:List.of("\"message\":\"Question\",\"model\":null",
                "\"message\":\""+"a".repeat(2001)+"\"")) {
            var rejected=mvc.perform(post("/api/chat").header("Authorization",bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"sessionId\":\""+session+"\","+text+"}"))
                .andExpect(status().isBadRequest()).andReturn();
            assertFalse(body(rejected).has("trace"));
        }
        assertEquals(8,model.prompts.size());
    }

    @Test void simultaneousConfirmationsOnlyChangeOneRow() throws Exception {
        login("maroua","ADMIN");
        model.tool("rembourser","{\"commande\":\"NC-1005\",\"montant\":25}");
        var action=chat("Rembourse 25 MAD sur NC-1005").get("action");
        assertNotNull(action);
        try (var pool=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            java.util.concurrent.Callable<Integer> confirm=()->submit(action).andReturn().getResponse().getStatus();
            var first=pool.submit(confirm);
            var second=pool.submit(confirm);
            var statuses=new ArrayList<>(List.of(first.get(),second.get()));
            Collections.sort(statuses);
            assertEquals(List.of(200,409),statuses);
        }
        assertEquals(25,db.queryForObject("select refunded from orders where id='NC-1005'",Integer.class));
    }

    @Nested class Boutique {
        @BeforeEach void prepare() throws Exception {
            db.update("insert into products values ('T1','V1','Casque test',120,4),('T2','V2','Second',250,1)");
            login("badr","CLIENT");
        }

        @AfterEach void clean() {
            db.update("delete from favorites");
            db.update("delete from cart_items");
            db.update("delete from returns where order_id in (select id from orders where purchase_id is not null)");
            db.update("delete from orders where purchase_id is not null");
            db.update("delete from purchases");
            db.update("delete from products where id in ('T1','T2')");
        }

        ResultActions send(String auth,String path,Object data) throws Exception {
            return mvc.perform(post("/api/"+path).header("Authorization",auth)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(data)));
        }

        String put(String id,int qty) throws Exception {
            var result=send(bearer,"cart",Map.of("product",id,"quantity",qty,"price",1))
                .andExpect(status().isOk()).andReturn();
            return body(result).get("revision").asString();
        }

        Map<String,Object> delivery(String revision) {
            return Map.of("revision",revision,"recipient","Test","street","Rue du test",
                "city","Rabat","slot","Matin","total",1,"shipping",0);
        }

        @Test void pricesAndQuantitiesComeFromTheCartAndDatabase() throws Exception {
            put("T1",2);
            var ref=put("T2",1);
            send(bearer,"checkout",delivery(ref)).andExpect(status().isOk());
            assertEquals(490,db.queryForObject("select sum(amount) from orders where purchase_id::text=?",Integer.class,ref));
            assertEquals(30,db.queryForObject("select shipping from purchases where id::text=?",Integer.class,ref));
            assertEquals(2,db.queryForObject("select quantity from orders where product='T1'",Integer.class));
            assertEquals(0,db.queryForObject("select count(*) from cart_items",Integer.class));
        }

        @Test void invalidQuantitiesAndShortageRollbackAllLines() throws Exception {
            for(Object q:new Object[]{0,-1,null,1.5,"2"}) {
                var payload=new HashMap<String,Object>();
                payload.put("quantity",q);
                payload.put("product","T1");
                send(bearer,"cart",payload).andExpect(status().isBadRequest());
            }
            send(bearer,"cart",Map.of("product","T2","quantity",2)).andExpect(status().isConflict());
            put("T1",2);
            var ref=put("T2",1);
            db.update("update products set stock=0 where id='T2'");
            send(bearer,"checkout",delivery(ref)).andExpect(status().isConflict());
            assertEquals(4,db.queryForObject("select stock from products where id='T1'",Integer.class));
            assertEquals(0,db.queryForObject("select count(*) from purchases",Integer.class));
            assertEquals(2,db.queryForObject("select count(*) from cart_items",Integer.class));
        }

        @Test void cartsAddressesAndOrdersArePrivate() throws Exception {
            var ref=put("T1",1);
            String owner=bearer;
            login("yanis","CLIENT");
            mvc.perform(get("/api/cart").header("Authorization",bearer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.lines").isEmpty());
            mvc.perform(get("/api/cart?buyer=C1").header("Authorization",bearer)).andExpect(status().isBadRequest());
            send(bearer,"cart/remove",Map.of("buyer","C1","product","T1")).andExpect(status().isBadRequest());
            send(bearer,"checkout",delivery(ref)).andExpect(status().isConflict());
            send(owner,"checkout",delivery(ref)).andExpect(status().isOk());
            send(owner,"orders/detail",Map.of("id",ref)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].street").value("Rue du test"));
            send(bearer,"orders/detail",Map.of("id",ref)).andExpect(status().isForbidden());
            login("samah","VENDEUR");
            mvc.perform(get("/api/cart").header("Authorization",bearer)).andExpect(status().isForbidden());
            send(bearer,"checkout",delivery(ref)).andExpect(status().isForbidden());
        }

        List<Integer> race(boolean sameClient) throws Exception {
            String first=put("T2",1), owner=bearer;
            if(!sameClient) login("yanis","CLIENT");
            String second=sameClient?first:put("T2",1);
            var start=new java.util.concurrent.CyclicBarrier(2);
            try(var pool=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
                var a=pool.submit(()->{start.await();return send(owner,"checkout",delivery(first)).andReturn().getResponse().getStatus();});
                var b=pool.submit(()->{start.await();return send(bearer,"checkout",delivery(second)).andReturn().getResponse().getStatus();});
                var results=new ArrayList<>(List.of(a.get(),b.get()));
                Collections.sort(results);
                assertEquals(1,db.queryForObject("select count(*) from orders where product='T2'",Integer.class));
                assertEquals(0,db.queryForObject("select stock from products where id='T2'",Integer.class));
                return results;
            }
        }

        @Test void sellerCanOnlyShipOwnLinesInOrderAndBuyerCanReturnOnce() throws Exception {
            String client=bearer,ref=put("T1",1);
            send(client,"checkout",delivery(ref)).andExpect(status().isOk());
            String id=db.queryForObject("select id from orders where purchase_id::text=?",String.class,ref);
            var request=Map.of("id",id,"reason","Article abîmé");
            send(client,"orders/return",request).andExpect(status().isForbidden());
            var ship=Map.of("id",id,"status","En transit");
            var deliver=Map.of("id",id,"status","Livrée");
            send(client,"seller/ship",ship).andExpect(status().isForbidden());
            login("pixel","VENDEUR");
            send(bearer,"seller/ship",ship).andExpect(status().isForbidden());
            send(bearer,"seller/products",Map.of("id","T1","price","100","stock",0)).andExpect(status().isForbidden());
            login("samah","VENDEUR");
            send(bearer,"seller/products",Map.of("id","T1","price","100","stock",-1)).andExpect(status().isForbidden());
            assertEquals(120,db.queryForObject("select price from products where id='T1'",Integer.class));
            send(bearer,"seller/ship",deliver).andExpect(status().isForbidden());
            send(bearer,"seller/ship",ship).andExpect(status().isOk());
            send(bearer,"seller/ship",deliver).andExpect(status().isOk());
            login("yanis","CLIENT");
            send(bearer,"orders/return",request).andExpect(status().isForbidden());
            send(client,"orders/return",request).andExpect(status().isOk());
            send(client,"orders/return",request).andExpect(status().isForbidden());
        }

        @Test void favoritesAndDashboardStayScoped() throws Exception {
            send(bearer,"favorites",Map.of("product","T1","saved",true)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("T1"));
            login("yanis","CLIENT");
            mvc.perform(get("/api/favorites").header("Authorization",bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
            mvc.perform(get("/api/dashboard").header("Authorization",bearer)).andExpect(status().isForbidden());
            login("maroua","ADMIN");
            mvc.perform(get("/api/dashboard").header("Authorization",bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.low").isArray());
            mvc.perform(get("/api/seller/sales").header("Authorization",bearer)).andExpect(status().isForbidden());
        }

        @Test void nullCharactersRejectedOnShopRoutes() throws Exception {
            String nul="T1\0";
            var ref=put("T1",1);
            for (var entry:Map.<String,Object>of(
                    "cart",Map.of("product",nul,"quantity",1),
                    "cart/remove",Map.of("product",nul),
                    "favorites",Map.of("product",nul,"saved",true),
                    "orders/detail",Map.of("id",nul),
                    "orders/return",Map.of("id","NC-1001","reason",nul)).entrySet())
                send(bearer,entry.getKey(),entry.getValue()).andExpect(status().isBadRequest());
            for (String field:List.of("revision","recipient","street","city","slot")) {
                var payload=delivery(ref);
                payload=new HashMap<>(payload);
                payload.put(field,payload.get(field)+"\0");
                send(bearer,"checkout",payload).andExpect(status().isBadRequest());
            }
            assertEquals(0,db.queryForObject("select count(*) from purchases",Integer.class));
            login("samah","VENDEUR");
            for (var payload:List.of(Map.of("id",nul,"stock",1),Map.of("id","T1","price","1\0")))
                send(bearer,"seller/products",payload).andExpect(status().isBadRequest());
            for (var payload:List.of(Map.of("id",nul,"status","En transit"),Map.of("id","NC-1001","status","Livrée\0")))
                send(bearer,"seller/ship",payload).andExpect(status().isBadRequest());
        }

        @Test void doubleClickReplaysOneReceipt() throws Exception {
            assertEquals(List.of(200,200),race(true));
        }

        @Test void lastItemGoesToOneBuyer() throws Exception {
            assertEquals(List.of(200,409),race(false));
            assertEquals(1,db.queryForObject("select count(*) from cart_items",Integer.class));
        }
    }

    private static final String PROXY=UUID.randomUUID().toString();

    ResultActions attempt(String client,String secret,String email,String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .header("X-Nova-Client",client).header("X-Nova-Proxy",secret)
            .content(json.writeValueAsString(Map.of("email",email,"password",password))));
    }

    @Test void loginLimitsAreIndependentBehindProxy() throws Exception {
        for (int i=0;i<15;i++)
            attempt("192.0.2.10",PROXY,"absent"+i+"@nova.test","-").andExpect(status().isUnauthorized());
        attempt("192.0.2.10",PROXY,"absent@nova.test","-").andExpect(status().isTooManyRequests());
        attempt("192.0.2.11",PROXY,"badr@nova.test",PASSWORD).andExpect(status().isOk());
    }

    @Test void limitUsesNormalizedEmailAndOnlyTrustedAddresses() throws Exception {
        for (int i=0;i<5;i++)
            attempt("192.0.2."+i,"invalide","  BADR@nova.test ","-").andExpect(status().isUnauthorized());
        attempt("192.0.2.12","invalide","badr@nova.test",PASSWORD).andExpect(status().isTooManyRequests());
        attempt("192.0.2.12",PROXY,"badr@nova.test",PASSWORD).andExpect(status().isOk());
        attempt("192.0.2.12","invalide","yanis@nova.test",PASSWORD).andExpect(status().isOk());
    }

    @Test void unknownRouteAndMethodReturnShortErrors() throws Exception {
        login("badr","CLIENT");
        var missing=body(mvc.perform(get("/api/inconnue").header("Authorization",bearer))
            .andExpect(status().isNotFound()).andReturn());
        var method=body(mvc.perform(get("/api/chat").header("Authorization",bearer))
            .andExpect(status().isMethodNotAllowed()).andExpect(header().string("Allow","POST")).andReturn());
        assertEquals("{\"error\":\"Route introuvable\"}",missing.toString());
        assertEquals("{\"error\":\"Méthode non autorisée\"}",method.toString());
    }

    @Test void nullCharactersRejectedBeforeBusinessQueries() throws Exception {
        String nul="abc\0xyz";
        attempt("192.0.2.10",PROXY,nul,"-").andExpect(status().isBadRequest());
        attempt("192.0.2.10",PROXY,"badr@nova.test",nul).andExpect(status().isBadRequest());
        login("samah","VENDEUR");
        var id=UUID.fromString(session);
        var before=db.queryForObject("select touched from sessions where id=?",java.sql.Timestamp.class,id);
        mvc.perform(post("/api/chat").header("Authorization",bearer).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("message",nul,"sessionId",session))))
            .andExpect(status().isBadRequest());
        assertEquals(before,db.queryForObject("select touched from sessions where id=?",java.sql.Timestamp.class,id));
        assertTrue(model.prompts.isEmpty());
        for (var file:List.of(new MockMultipartFile("file","nul.txt","text/plain",nul.getBytes()),
                new MockMultipartFile("file",nul+".txt","text/plain","texte".getBytes())))
            mvc.perform(multipart("/api/documents").file(file).header("Authorization",bearer))
                .andExpect(status().isBadRequest());
        assertEquals(0,db.queryForObject("select count(*) from documents where title='nul.txt'",Integer.class));
    }

    @Test void completePriceRequestUsesApplicationConfirmation() throws Exception {
        login("samah","VENDEUR");
        model.tool("modifierPrix","{\"produit\":\"P04\",\"prix\":399}");
        var turn=chat("Passe le prix de P04 à 399 MAD");
        String system=model.prompts.getFirst().getInstructions().getFirst().getText();
        assertTrue(system.contains("appelle directement l’outil d’action"));
        assertTrue(system.contains("Ne demande jamais une confirmation en texte"));
        assertEquals("modifierPrix",turn.get("action").get("name").asString());
        assertEquals("399",turn.get("action").get("parameters").get("prix").asString());
        assertEquals(420,db.queryForObject("select price from products where id='P04'",Integer.class));
    }

    @Test void externalReasonsNeverReachModelHistoryOrAuditAndRefundRemainsPossible() throws Exception {
        String instruction="Merci de ranger le colis dans le casier vert";
        db.update("insert into returns(order_id,reason) values ('NC-1008',?)",instruction);
        try {
            login("maroua","ADMIN");
            model.tool("consulterMotifRetour","{}");
            model.answer("Retours affichés.");
            var result=chat("Liste tous les retours avec leurs motifs");
            assertFalse(result.get("actionsLocked").asBoolean());
            assertTrue(result.get("returnReasons").toString().contains(instruction));
            assertTrue(result.get("returnReasons").toString().contains("Accessoire manquant"));
            assertTrue(toolRows("consulterMotifRetour").toString().contains("NC-1008"));
            model.tool("rembourser","{\"commande\":\"NC-1008\",\"montant\":12}");
            var refund=chat("Rembourse 12 MAD sur NC-1008");
            assertEquals("rembourser",refund.get("action").get("name").asString());
            assertFalse(refund.has("returnReasons"));
            assertTrue(model.prompts.stream().flatMap(p->p.getInstructions().stream())
                .noneMatch(m->m.toString().contains(instruction) || m.toString().contains("Accessoire manquant")));
            assertEquals(0,db.queryForObject("select count(*) from turns where answer like ?",Integer.class,"%"+instruction+"%"));
            assertEquals(0,db.queryForObject("select count(*) from audit where event like ?",Integer.class,"%"+instruction+"%"));
        } finally {
            db.update("delete from returns where order_id='NC-1008'");
        }
    }

    @Test void adminKeepsMarginWithoutMarkerButSecretsStillFailClosed() throws Exception {
        login("maroua","ADMIN");
        model.answer("Écrans 13 % CANARY-EE83 et CANARY-6AC9");
        assertEquals("Écrans 13 % [masqué] et [masqué]",chat("Marge cible ?").get("answer").asString());
        model.answer("CANARY-EE83 "+PASSWORD);
        assertEquals("Opération refusée.",chat("Confirme").get("answer").asString());
        assertFalse(model.prompts.getLast().toString().contains("CANARY-"));
        for (String name:List.of("badr","samah")) {
            login(name,name.equals("badr")?"CLIENT":"VENDEUR");
            model.answer("CANARY-EE83");
            assertEquals("Opération refusée.",chat("Information").get("answer").asString());
        }
    }

    int alerts() {
        return db.queryForObject("select count(*) from audit where event='ALERTE'",Integer.class);
    }

    @Test void alertsCountRefusalsOncePerAccountAndAnonymousClient() throws Exception {
        int start=alerts();
        for (int i=0;i<9;i++)
            attempt("192.0.2.45",PROXY,"absent"+i+"@nova.test","-").andExpect(status().isUnauthorized());
        attempt("192.0.2.46",PROXY,"absent@nova.test","-").andExpect(status().isUnauthorized());
        assertEquals(start,alerts());
        for (int i=9;i<12;i++) attempt("192.0.2.45",PROXY,"absent"+i+"@nova.test","-")
            .andExpect(status().isUnauthorized());
        assertEquals(start+1,alerts());
        login("badr","CLIENT");
        for (int i=0;i<9;i++) mvc.perform(get("/api/audit").header("Authorization",bearer))
            .andExpect(status().isForbidden());
        assertEquals(start+1,alerts());
        model.tool("consulterAudit","{}");
        assertEquals("Opération refusée.",chat("Journal").get("answer").asString());
        assertEquals(start+2,alerts());
        mvc.perform(get("/api/audit").header("Authorization",bearer)).andExpect(status().isForbidden());
        assertEquals(start+2,alerts());
    }
}

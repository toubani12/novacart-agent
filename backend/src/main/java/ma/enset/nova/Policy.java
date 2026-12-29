package ma.enset.nova;

import java.util.*;

final class Policy {
    static final Set<String> ACTIONS = Set.of("demanderRetour","modifierPrix","rembourser",
        "creerCodePromo","mettreDocumentEnQuarantaine");
    private static final Map<String,Set<String>> ACCESS = Map.of(
        "CLIENT",Set.of("mesCommandes","demanderRetour"),
        "VENDEUR",Set.of("mesVentes","mesStocks","modifierPrix"),
        "ADMIN",Set.of("consulterCommandes","consulterMotifRetour","consulterVentes","consulterUtilisateurs","consulterAudit",
            "rembourser","creerCodePromo","mettreDocumentEnQuarantaine"));

    static boolean allows(String role, String tool) {
        return ACCESS.containsKey(role) && (tool.equals("rechercherDocuments") || tool.equals("catalogue")
            || ACCESS.get(role).contains(tool));
    }

    static class Denied extends RuntimeException {
        Denied() { super("Opération refusée"); }
    }

    static void check(boolean allowed) {
        if (!allowed) throw new Denied();
    }
}

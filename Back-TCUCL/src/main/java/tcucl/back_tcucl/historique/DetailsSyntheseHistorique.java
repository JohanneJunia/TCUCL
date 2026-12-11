package tcucl.back_tcucl.historique;

import java.io.*;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;

/** Valeurs publiées dans le classeur, sans recalcul des postes ni substitution de zéros. */
public record DetailsSyntheseHistorique(Map<String, BigDecimal> valeurs, List<String> avertissements) {
    static final String VERSION_ANALYSE = "versionAnalyseScopes";
    static final String FORMATION_CONTINUE_OMISE = "mobiliteFormationContinueOmise";
    private static final Map<String,String> SCOPES = Map.ofEntries(
        Map.entry("Emissions directes des sources fixes de combustion", "emissionDirecteCombustion"),
        Map.entry("Emissions directes des sources mobiles à moteur thermique", "emissionDirecteMoteurThermique"),
        Map.entry("Emissions directes des procédés hors énergie", "emissionDirecteHorsEnergie"),
        Map.entry("Emissions directes fugitives", "emissionDirecteFugitives"),
        Map.entry("Emissions issues de la biomasse (sols et forêts)", "emissionBiomasse"),
        Map.entry("Emissions indirectes liées à la consommation d'électricité", "emissionIndirecteConsoElec"),
        Map.entry("Emissions indirectes liées à la consommation de vapeur, chaleur, froid", "emissionIndirecteConsoVapeurChaleurFroid"),
        Map.entry("Emissions liées à l'énergie non incluse dans les catégories « émissions directes de GES » et « émissions de GES à énergie indirectes »", "emissionNonIncluseDansDirectOuIndirecte"),
        Map.entry("Achats de produits ou services", "achatProduitOuService"),
        Map.entry("Immobilisations de biens", "immobilisationBien"),
        Map.entry("Déchets", "dechet"),
        Map.entry("Transport de marchandise amont", "transportMarchandiseAmont"),
        Map.entry("Déplacements professionnels", "deplacementProfessionnel"),
        Map.entry("Actifs en leasing amont", "leasingAmont"),
        Map.entry("Investissements", "investissement"),
        Map.entry("Transport de visiteurs et de clients", "transportVisiteursClients"),
        Map.entry("Transport de marchandise aval", "transportMarchandiseAval"),
        Map.entry("Utilisation des produits vendus", "utilisationProduitVendu"),
        Map.entry("Fin de vie des produits vendus", "finVieProduitVendu"),
        Map.entry("Franchise aval", "franchiseAval"),
        Map.entry("Leasing aval", "leasingAval"),
        Map.entry("Déplacements domicile travail", "deplacementDomicileTravail"),
        Map.entry("Autres émissions indirectes", "autreEmissionIndirecte"));
    private static final Map<String,String> ENERGIE = Map.of(
        "SURFACE TOTALE BATIMENTS", "surfaceTotaleBatiments",
        "CONSOMMATION D'ENERGIE FINALE PAR M²", "consoEnergieFinaleParM2",
        "CONSOMMATION D'ENERGIE PRIMAIRE PAR M²", "consoEnergiePrimaireParM2",
        "INTENSITE CARRBONE PAR M²", "intensiteCarboneParM2",
        "INTENSITE CARBONE PAR M²", "intensiteCarboneParM2");

    static DetailsSyntheseHistorique lire(byte[] source, BigDecimal total) throws IOException {
        try (var w = new XSSFWorkbook(new ByteArrayInputStream(source))) { return lire(w,total); }
    }

    static DetailsSyntheseHistorique lire(Workbook w, BigDecimal total) {
        var valeurs = new LinkedHashMap<String,BigDecimal>();
        var alertes = new ArrayList<String>();
        var vus = new HashSet<String>();
        var libelles = new HashMap<String,String>();
        SCOPES.forEach((label,champ) -> libelles.put(LecteurBilan.cle(label),champ));
        libelles.put("EMISSIONS INDIRECTES LIEES A LA CONSOMMATION D'ELECTRCITE", "emissionIndirecteConsoElec");
        boolean scopes = false;
        boolean trouve = false;
        for (Sheet feuille : w) {
            if (LecteurBilan.cle(feuille.getSheetName()).equals("ACCUEIL")) {
                for (Row r : feuille) {
                    Cell c = r.getCell(1);
                    if (c == null || c.getCellType() != CellType.STRING) continue;
                    String label = LecteurBilan.cle(c.getStringCellValue());
                    if (label.startsWith("BILAN PAR SCOPE")) { scopes = true; trouve = true; continue; }
                    if (!scopes) continue;
                    if (label.equals("BILAN CARBONE TOTALE") || label.equals("BILAN CARBONE TOTAL")) {
                        lireValeur(r.getCell(2),"bilanCarboneTotalScope",valeurs,alertes,vus); continue;
                    }
                    if (label.equals("EMISSIONS EVITEES")) {
                        lireValeur(r.getCell(2),"emissionEvitee",valeurs,alertes,vus); break;
                    }
                    String champ = libelles.get(label.replaceFirst("^\\d+\\s*[./]\\s*", ""));
                    if (champ != null) lireValeur(r.getCell(2),champ,valeurs,alertes,vus);
                }
            }
            if (LecteurBilan.cle(feuille.getSheetName()).equals("ENERGIE")) {
                for (Row r : feuille) {
                    Cell c = r.getCell(0);
                    if (c == null || c.getCellType() != CellType.STRING) continue;
                    String champ = ENERGIE.get(LecteurBilan.cle(c.getStringCellValue()));
                    if (champ == null) continue;
                    Object unite;
                    try { unite = LecteurBilan.valeur(r.getCell(2)); }
                    catch (RuntimeException e) { alertes.add("ENERGIE : unité illisible pour " + champ); continue; }
                    String attendue = champ.equals("surfaceTotaleBatiments") ? "M²" : champ.equals("intensiteCarboneParM2") ? "KGCO2E/M²" : "KWH/M²";
                    if (unite == null || !LecteurBilan.cle(unite.toString()).equals(attendue)) {
                        alertes.add("ENERGIE : unité inattendue pour " + c.getStringCellValue()); continue;
                    }
                    lireValeur(r.getCell(1),champ,valeurs,alertes,vus);
                }
            }
        }
        if (!trouve) alertes.add("Bilan historique : section des scopes absente.");
        long nonRenseignes = SCOPES.values().stream().filter(k -> !valeurs.containsKey(k)).count();
        if (nonRenseignes > 0) alertes.add("Bilan historique : " + nonRenseignes + " poste(s) de scope non renseigné(s) dans le classeur (—, et non zéro).");
        BigDecimal scope = valeurs.get("bilanCarboneTotalScope");
        BigDecimal somme = SCOPES.values().stream().map(valeurs::get).filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add);
        if (scope == null) alertes.add("Bilan historique : total des scopes absent.");
        else {
            if (scope.subtract(somme).abs().compareTo(new BigDecimal("0.01")) > 0)
                alertes.add("Bilan historique : le total des scopes diffère de la somme des postes renseignés.");
            if (total != null && total.subtract(scope).abs().compareTo(new BigDecimal("0.01")) > 0)
                alertes.add("Bilan historique : écart secteur/scopes de " + total.subtract(scope).abs().setScale(2,java.math.RoundingMode.HALF_UP).toPlainString() + " tCO₂e dans le classeur source. Les deux totaux sont conservés.");
        }
        BigDecimal surface = valeurs.get("surfaceTotaleBatiments");
        if (surface != null && surface.signum() > 0 && total != null)
            valeurs.put("bilanCarboneTotalParM2", total.multiply(BigDecimal.valueOf(1000)).divide(surface,MathContext.DECIMAL64));
        else alertes.add("Bilan historique : surface positive indisponible, bilan par m² non calculable.");
        if (!valeurs.containsKey("consoEnergieFinaleParM2") || !valeurs.containsKey("intensiteCarboneParM2"))
            alertes.add("Bilan historique : indicateurs énergétiques par m² incomplets.");
        valeurs.put(VERSION_ANALYSE,BigDecimal.ONE);
        BigDecimal omission=formationContinueOmise(w);
        if(omission!=null) valeurs.put(FORMATION_CONTINUE_OMISE,omission);
        return new DetailsSyntheseHistorique(valeurs,alertes);
    }

    // Signature structurelle du modèle : on ne déduit jamais une omission du seul montant.
    private static Cell cellule(Sheet s,int row,int col){
        return s==null||s.getRow(row-1)==null?null:s.getRow(row-1).getCell(col-1);
    }
    private static String formule(Cell c){
        if(c==null||c.getCellType()!=CellType.FORMULA)return "";
        StringBuilder normalisee=new StringBuilder();
        boolean dansNom=false;
        for(char ch:c.getCellFormula().toUpperCase(Locale.ROOT).toCharArray()){
            if(ch=='\'')dansNom=!dansNom;
            if(dansNom||(!Character.isWhitespace(ch)&&ch!='$'))normalisee.append(ch);
        }
        return normalisee.toString().replaceFirst("^\\+","");
    }
    private static boolean libelle(Cell c,String attendu){
        return c!=null && c.getCellType()==CellType.STRING && LecteurBilan.cle(c.getStringCellValue()).equals(attendu);
    }
    private static BigDecimal nombrePositif(Cell c){
        Object v=LecteurBilan.valeur(c);
        if(!(v instanceof BigDecimal n)||n.signum()<0||!Float.isFinite(n.floatValue()))throw new IllegalArgumentException("Montant non fiable");
        return n;
    }
    private static boolean proche(BigDecimal a,BigDecimal b){return a.subtract(b).abs().compareTo(new BigDecimal("0.01"))<=0;}
    private static BigDecimal formationContinueOmise(Workbook w){
        try{
            Sheet a=w.getSheet("ACCUEIL"),m=w.getSheet("MOB INTERNATIO"),fr=w.getSheet("AUTRE MOB FR");
            Cell secteur=cellule(a,21,3),scope=cellule(a,52,3);
            if(!libelle(cellule(a,21,2),"DEPLACEMENTS INTERNATIONAUX")
                    || !libelle(cellule(a,52,2),"13. DEPLACEMENTS PROFESSIONNELS")
                    || !libelle(cellule(m,128,8),"FORM CONTINUE")
                    || !libelle(cellule(m,131,3),"EUROPE") || !libelle(cellule(m,132,3),"HORS EUROPE")
                    || !formule(secteur).equals("SUM('MOB INTERNATIO'!E131:H132)")
                    || !formule(scope).equals("'AUTRE MOB FR'!D16+SUM('MOB INTERNATIO'!E131:G132)")) return null;
            BigDecimal inclus=BigDecimal.ZERO,omis=BigDecimal.ZERO;
            for(int r=131;r<=132;r++){
                for(int c=5;c<=7;c++) inclus=inclus.add(nombrePositif(cellule(m,r,c)));
                omis=omis.add(nombrePositif(cellule(m,r,8)));
            }
            // Contrôler les résultats mis en cache, les références et les sous-totaux.
            if(omis.signum()<=0 || !proche(nombrePositif(secteur),inclus.add(omis))
                    || !proche(nombrePositif(scope),nombrePositif(cellule(fr,16,4)).add(inclus))) return null;
            return omis;
        }catch(RuntimeException e){return null;}
    }

    private static void lireValeur(Cell c, String champ, Map<String,BigDecimal> valeurs, List<String> alertes, Set<String> vus) {
        if (!vus.add(champ)) { valeurs.remove(champ); alertes.add(("emissionEvitee".equals(champ)?"Émissions évitées (hors bilan) : ":"")+"Bilan historique : libellé ambigu pour " + champ); return; }
        try {
            Object brut = LecteurBilan.valeur(c);
            if (brut == null || brut.toString().isBlank()) return;
            BigDecimal n = LecteurBilan.nombre(brut);
            if (!Float.isFinite(n.floatValue())) throw new IllegalArgumentException("valeur hors limites");
            valeurs.put(champ,n);
        } catch (RuntimeException e) { alertes.add(("emissionEvitee".equals(champ)?"Émissions évitées (hors bilan) : ":"")+c.getSheet().getSheetName()+"!"+c.getAddress()+" : résultat historique illisible."); }
    }

    BigDecimal sommeScopes() {
        return SCOPES.values().stream().map(valeurs::get).filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add);
    }

    private Float nombre(String champ) { var n = valeurs.get(champ); return n == null ? null : n.floatValue(); }
    void appliquer(SyntheseEGESResultatDto dto) {
        dto.setEmissionDirecteCombustion(nombre("emissionDirecteCombustion"));
        dto.setEmissionDirecteMoteurThermique(nombre("emissionDirecteMoteurThermique"));
        dto.setEmissionDirecteHorsEnergie(nombre("emissionDirecteHorsEnergie"));
        dto.setEmissionDirecteFugitives(nombre("emissionDirecteFugitives"));
        dto.setEmissionBiomasse(nombre("emissionBiomasse"));
        dto.setEmissionIndirecteConsoElec(nombre("emissionIndirecteConsoElec"));
        dto.setEmissionIndirecteConsoVapeurChaleurFroid(nombre("emissionIndirecteConsoVapeurChaleurFroid"));
        dto.setEmissionNonIncluseDansDirectOuIndirecte(nombre("emissionNonIncluseDansDirectOuIndirecte"));
        dto.setAchatProduitOuService(nombre("achatProduitOuService"));
        dto.setImmobilisationBien(nombre("immobilisationBien"));
        dto.setDechet(nombre("dechet"));
        dto.setTransportMarchandiseAmont(nombre("transportMarchandiseAmont"));
        dto.setDeplacementProfessionnel(nombre("deplacementProfessionnel"));
        dto.setLeasingAmont(nombre("leasingAmont"));
        dto.setInvestissement(nombre("investissement"));
        dto.setTransportVisiteursClients(nombre("transportVisiteursClients"));
        dto.setTransportMarchandiseAval(nombre("transportMarchandiseAval"));
        dto.setUtilisationProduitVendu(nombre("utilisationProduitVendu"));
        dto.setFinVieProduitVendu(nombre("finVieProduitVendu"));
        dto.setFranchiseAval(nombre("franchiseAval"));
        dto.setLeasingAval(nombre("leasingAval"));
        dto.setDeplacementDomicileTravail(nombre("deplacementDomicileTravail"));
        dto.setAutreEmissionIndirecte(nombre("autreEmissionIndirecte"));
        dto.setBilanCarboneTotalScope(nombre("bilanCarboneTotalScope"));
        dto.setEmissionEvitee(nombre("emissionEvitee"));
        dto.setSurfaceTotaleBatiments(nombre("surfaceTotaleBatiments"));
        dto.setConsoEnergieFinaleParM2(nombre("consoEnergieFinaleParM2"));
        dto.setConsoEnergiePrimaireParM2(nombre("consoEnergiePrimaireParM2"));
        dto.setIntensiteCarboneParM2(nombre("intensiteCarboneParM2"));
        dto.setBilanCarboneTotalParM2(nombre("bilanCarboneTotalParM2"));
        avertissements.forEach(dto::ajouterAvertissementCalcul);
    }
}

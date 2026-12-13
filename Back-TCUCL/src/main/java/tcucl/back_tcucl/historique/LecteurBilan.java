package tcucl.back_tcucl.historique;

import java.io.*;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

public class LecteurBilan {
    public record Cellule(String adresse, Object valeur, boolean formule, String format) {
        public Cellule(String adresse,Object valeur,boolean formule) { this(adresse,valeur,formule,null); }
    }
    public record LigneFacteur(String adresse, String categorie, String type, String unite, BigDecimal valeur) {}
    public record Poste(String nom, List<Cellule> cellules) {}
    public record Bilan(int annee, int salaries, int etudiants, String nomSource,
                        Map<String,BigDecimal> secteurs, BigDecimal total,
                        List<Poste> postes, List<LigneFacteur> facteurs, List<String> avertissements, List<String> erreurs,
                        DetailsSyntheseHistorique details) {
        public Bilan(int annee, int salaries, int etudiants, String nomSource, Map<String,BigDecimal> secteurs, BigDecimal total,
                     List<Poste> postes, List<LigneFacteur> facteurs, List<String> avertissements, List<String> erreurs) {
            this(annee,salaries,etudiants,nomSource,secteurs,total,postes,facteurs,avertissements,erreurs,null);
        }
    }

    static final List<String> POSTES = List.of("ENERGIE","EMISSIONS FUGITIVES","MOBILITE DOM-TRAV",
        "AUTRE MOB FR","MOB INTERNATIO","BATIMENTS","PARKINGS","AUTO","NUMERIQUE","AUTRES IMMOB",
        "ACHATS","DECHETS","FACTEURS EMISSION");
    static final List<String> SECTEURS = List.of("Emissions fugitives","Energie","Déplacements domicile - travail",
        "Autres déplacements France","Déplacements internationaux","Bâtiments, mobilier et parkings",
        "Numérique","Autres immobilisations","Achats","Déchets");
    static String cle(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}","")
            .replace('’','\'').strip().replaceAll("\\s+"," ").toUpperCase(Locale.ROOT);
    }
    static Object valeur(Cell c) {
        if (c == null) return null;
        CellType t = c.getCellType();
        if (t == CellType.FORMULA) {
            String f = c.getCellFormula();
            if (f.matches("[+-]?\\d+(\\.\\d+)?")) return new BigDecimal(f);
            if (c instanceof org.apache.poi.xssf.usermodel.XSSFCell xc && xc.getRawValue() == null)
                throw new IllegalArgumentException("formule sans résultat enregistré");
            t = c.getCachedFormulaResultType();
        }
        return switch (t) {
            case NUMERIC -> DateUtil.isCellDateFormatted(c) ? c.getLocalDateTimeCellValue().toString()
                : BigDecimal.valueOf(c.getNumericCellValue()).stripTrailingZeros();
            case STRING -> c.getStringCellValue().strip();
            case BOOLEAN -> c.getBooleanCellValue();
            case ERROR -> throw new IllegalArgumentException("erreur Excel " + FormulaError.forInt(c.getErrorCellValue()).getString());
            default -> null;
        };
    }
    static BigDecimal nombre(Object v) {
        if (v instanceof BigDecimal n) return n;
        return new BigDecimal(String.valueOf(v).strip().replace("\u202f","").replace("\u00a0","").replace(',','.'));
    }
    static int entier(Map<String,Object> accueil,String champ,List<String> erreurs) {
        try {
            int n=nombre(accueil.get(cle(champ))).intValueExact();
            if(n<0) throw new ArithmeticException();
            return n;
        } catch(RuntimeException e) { erreurs.add("ACCUEIL — "+champ+" : entier positif ou nul attendu."); return 0; }
    }
    /** Catégories connues de l'application, indexées par libellé normalisé. */
    private static final Map<String,String> CATEGORIES=categories();
    private static Map<String,String> categories() {
        var out=new HashMap<String,String>();
        for(var f:tcucl.back_tcucl.entity.facteurEmission.FacteurEmissionParametre.class.getFields()) {
            if(f.getType()!=String.class || !java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            try { String v=(String)f.get(null); out.put(cle(v),v); } catch(IllegalAccessException ignored) { /* champ public */ }
        }
        return Map.copyOf(out);
    }
    /** Libellé de l'application pour une catégorie du classeur ; tolère une lettre finale (RAPIDE/RAPIDEE, Autre/Autres). */
    static String categorie(String libelle) {
        String k=cle(libelle);
        if(CATEGORIES.containsKey(k)) return CATEGORIES.get(k);
        var proches=CATEGORIES.entrySet().stream().filter(e -> {
            String c=e.getKey();
            return c.length()==k.length()+1 && c.startsWith(k) || k.length()==c.length()+1 && k.startsWith(c);
        }).map(Map.Entry::getValue).toList();
        return proches.size()==1?proches.get(0):null;
    }
    private static boolean aSousCategories(String parent) {
        String prefixe=cle(parent)+" - ";
        return CATEGORIES.keySet().stream().anyMatch(k -> k.startsWith(prefixe));
    }
    /** Valeur affichée d'une cellule : une cellule fusionnée porte la valeur de son coin supérieur gauche. */
    private static Object visible(Sheet feuille,Map<org.apache.poi.ss.util.CellAddress,org.apache.poi.ss.util.CellRangeAddress> fusions,int ligne,int colonne) {
        var zone=fusions.get(new org.apache.poi.ss.util.CellAddress(ligne,colonne));
        int l=zone==null?ligne:zone.getFirstRow(), c=zone==null?colonne:zone.getFirstColumn();
        Row r=feuille.getRow(l);
        return r==null?null:valeur(r.getCell(c));
    }
    private static boolean vide(Object v) { return v==null || v instanceof String s && s.isBlank(); }
    private static String colonne(int c) { return org.apache.poi.ss.util.CellReference.convertNumToColString(c); }

    /**
     * Lecture de la feuille normalisée FACTEURS EMISSION telle qu'elle s'affiche :
     * unités et libellés fusionnés sur plusieurs lignes, sous-titres (ex. « TRAIN en distance »
     * sous « MOBILITE LONGUE DISTANCE ») et tableaux croisés (bâtiments, parkings et voiries).
     * Aucune valeur n'est déduite : une ligne sans unité visible garde une unité vide.
     */
    private static void lireFacteurs(Sheet feuille,List<LigneFacteur> facteurs,List<String> alertes) {
        var fusions=new HashMap<org.apache.poi.ss.util.CellAddress,org.apache.poi.ss.util.CellRangeAddress>();
        for(var zone:feuille.getMergedRegions())
            for(int l=zone.getFirstRow();l<=zone.getLastRow();l++)
                for(int c=zone.getFirstColumn();c<=zone.getLastColumn();c++)
                    fusions.put(new org.apache.poi.ss.util.CellAddress(l,c),zone);
        String categorie="", parent=null;
        Map<Integer,String> structures=null; String uniteTableau="";
        for(Row r:feuille) {
            int ligne=r.getRowNum();
            try {
                if(!(visible(feuille,fusions,ligne,0) instanceof String type) || type.isBlank()) continue;
                Object brutB=valeur(r.getCell(1));
                if(vide(brutB) && !fusions.containsKey(new org.apache.poi.ss.util.CellAddress(ligne,1))
                        || fusions.containsKey(new org.apache.poi.ss.util.CellAddress(ligne,1)) && fusions.get(new org.apache.poi.ss.util.CellAddress(ligne,1)).getFirstColumn()==0) {
                    // Titre de bloc : catégorie connue, ou sous-catégorie du bloc courant.
                    structures=null;
                    String connue=categorie(type);
                    String sous=parent==null?null:categorie(parent+" - "+type);
                    if(connue!=null) { categorie=connue; parent=connue; }
                    else if(sous!=null) categorie=sous;
                    else { categorie=type; parent=aSousCategories(type)?type:null; }
                    continue;
                }
                if(brutB instanceof String && parent!=null && aSousCategories(parent)) {
                    // En-tête de tableau croisé : une colonne par type de structure.
                    structures=new TreeMap<>();
                    for(int c=1;c<r.getLastCellNum();c++)
                        if(valeur(r.getCell(c)) instanceof String s && !s.isBlank()) structures.put(c,s);
                    var unite=java.util.regex.Pattern.compile("\\ben\\s+(\\S+)").matcher(type);
                    uniteTableau=unite.find()?unite.group(1):"";
                    continue;
                }
                if(structures!=null) {
                    String cat=parent==null?null:categorie(parent+" - "+type);
                    if(cat==null) { alertes.add("FACTEURS EMISSION!A"+(ligne+1)+" : ligne de tableau non reconnue ("+type+")."); continue; }
                    for(var s:structures.entrySet()) {
                        Object v=valeur(r.getCell(s.getKey()));
                        if(!(v instanceof BigDecimal n)) continue;
                        facteurs.add(new LigneFacteur(colonne(s.getKey())+(ligne+1),cat,
                            cle(s.getValue()).replace(' ','_'),uniteTableau,n));
                    }
                    continue;
                }
                Object n=brutB, unite=visible(feuille,fusions,ligne,2);
                if(n==null) continue;
                if(n instanceof String && cle(type).equals("TYPE")) continue;
                try { facteurs.add(new LigneFacteur("B"+(ligne+1),categorie,type,unite instanceof String u?u:"",nombre(n))); }
                catch(NumberFormatException ignored) { /* en-tête ou note textuelle */ }
            } catch(IllegalArgumentException ex) { alertes.add("Facteur illisible ligne "+(ligne+1)); }
        }
    }

    public Bilan lire(byte[] contenu) throws IOException {
        var erreurs=new ArrayList<String>(); var alertes=new ArrayList<String>();
        var facteurs=new ArrayList<LigneFacteur>();
        var postes=new ArrayList<Poste>(); var accueil=new HashMap<String,Object>();
        var vus=new HashSet<String>();
        try (var w=new XSSFWorkbook(new ByteArrayInputStream(contenu))) {
            for (Sheet s:w) {
                String nom=cle(s.getSheetName());
                if (!vus.add(nom)) { erreurs.add("Feuille ambiguë : "+nom); continue; }
                if(nom.equals("ACCUEIL")) {
                    for(Row r:s) {
                        Cell titre=r.getCell(1);
                        if(titre==null || titre.getCellType()!=CellType.STRING) continue;
                        String k=cle(titre.getStringCellValue());
                        if(k.startsWith("BILAN PAR SCOPE")) break;
                        if(!k.isEmpty() && r.getCell(2)!=null) {
                            try {
                                Object v=valeur(r.getCell(2));
                                if(v!=null && accueil.putIfAbsent(k,v)!=null)
                                    erreurs.add("ACCUEIL — libellé répété : "+k);
                                if(v instanceof BigDecimal n && n.signum()!=0 && r.getCell(2).getCellType()!=CellType.FORMULA
                                        && SECTEURS.stream().anyMatch(x -> cle(x).equals(k)))
                                    alertes.add("ACCUEIL!C"+(r.getRowNum()+1)+" : « "+titre.getStringCellValue().strip()+" » saisi directement ("
                                        +n.toPlainString()+" tCO₂e), sans lien avec l'onglet d'activité : ce montant ne peut pas être recalculé.");
                            } catch(IllegalArgumentException ex) { alertes.add("ACCUEIL!C"+(r.getRowNum()+1)+" : "+ex.getMessage()); }
                        }
                    }
                } else if(POSTES.contains(nom)) {
                    if(nom.equals("FACTEURS EMISSION")) lireFacteurs(s,facteurs,alertes);
                    var cells=new ArrayList<Cellule>();
                    for(Row r:s) for(Cell c:r) {
                        try {
                            Object v=valeur(c);
                            if(v!=null && !"".equals(v)) cells.add(new Cellule(c.getAddress().formatAsString(),v,c.getCellType()==CellType.FORMULA,c.getCellStyle().getDataFormatString()));
                        } catch(IllegalArgumentException ex) {
                            alertes.add(nom+"!"+c.getAddress()+" : "+ex.getMessage());
                        }
                    }
                    if(cells.isEmpty()) erreurs.add("Feuille vide : "+nom);
                    postes.add(new Poste(nom,cells));
                } else if(!Set.of("TRAJECTOIRE","PILOTAGE","SUIVI").contains(nom)) {
                    alertes.add("Feuille supplémentaire conservée dans le classeur source : "+s.getSheetName());
                }
            }
        }
        for(String p:POSTES) if(!vus.contains(p)) erreurs.add("Feuille manquante : "+p);
        int annee=entier(accueil,"Année",erreurs);
        if(annee<1900 || annee>9999) erreurs.add("ACCUEIL — année hors limites.");
        int salaries=entier(accueil,"Nombre de salariés",erreurs);
        int etudiants=entier(accueil,"Nombre d'étudiants",erreurs);
        var secteurs=new LinkedHashMap<String,BigDecimal>(); BigDecimal total=null;
        for(String k:SECTEURS) {
            try { secteurs.put(k,nombre(accueil.get(cle(k)))); }
            catch(NumberFormatException e) { erreurs.add("ACCUEIL — résultat manquant ou illisible : "+k); }
        }
        try { total=nombre(accueil.get(cle("Bilan carbone totale"))); }
        catch(NumberFormatException e) { erreurs.add("ACCUEIL — total manquant ou illisible."); }
        if(total!=null && secteurs.size()==SECTEURS.size() &&
            total.subtract(secteurs.values().stream().reduce(BigDecimal.ZERO,BigDecimal::add)).abs().compareTo(new BigDecimal("0.01"))>0)
            erreurs.add("ACCUEIL — le total diffère de la somme des secteurs de plus de 0,01 tCO₂e.");
        var details = DetailsSyntheseHistorique.lire(contenu,total);
        alertes.addAll(details.avertissements());
        return new Bilan(annee,salaries,etudiants,String.valueOf(accueil.getOrDefault(cle("Nom établissement"),"")),
            secteurs,total,postes,facteurs,alertes,erreurs,details);
    }
}

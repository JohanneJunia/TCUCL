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
    private static void lireFacteurs(Sheet feuille,List<LigneFacteur> facteurs,List<String> alertes) {
        String categorie="";
        for(Row r:feuille) {
            Cell a=r.getCell(0);
            if(a==null || a.getCellType()!=CellType.STRING) continue;
            String type=a.getStringCellValue().strip();
            if(type.isEmpty()) continue;
            try {
                Object n=valeur(r.getCell(1)), unite=valeur(r.getCell(2));
                if(n==null && unite==null) { categorie=type; continue; }
                if(n==null || !(unite instanceof String u) || u.isBlank()) continue;
                if(n instanceof String && cle(type).equals("TYPE")) continue;
                try { facteurs.add(new LigneFacteur("B"+(r.getRowNum()+1),categorie,type,u,nombre(n))); }
                catch(NumberFormatException ignored) { /* en-tête ou note textuelle */ }
            } catch(IllegalArgumentException ex) { alertes.add("Facteur illisible ligne "+(r.getRowNum()+1)); }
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

package tcucl.back_tcucl.historique;

import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Classeur de l'ancien modèle (version 1.2, utilisé jusqu'aux bilans 2023-2024) : un onglet « AUTRES DEPLACEMENTS »
 * au lieu de « AUTRE MOB FR » et « MOB INTERNATIO », des colonnes et des lignes placées autrement.
 *
 * <p>La conversion ne calcule rien : elle recopie chaque cellule de l'ancien classeur à l'adresse correspondante du
 * modèle courant, d'après des zones vérifiées par leurs libellés. Une feuille dont un libellé de contrôle diffère
 * n'est pas convertie (erreur bloquante), plutôt que d'être lue à de mauvaises adresses. Les libellés du modèle
 * courant (fichier {@code modele-courant.tsv}) complètent les cellules absentes de l'ancien modèle.</p>
 */
final class AncienModeleV12 {
    private AncienModeleV12() {}
    static final String MARQUEUR = "Ancien modèle (version 1.2)";
    /** Lignes {@code de..a} de l'ancien onglet recopiées à partir de la ligne {@code vers}, colonnes « ancienne>nouvelle ». */
    private record Zone(int de, int a, int vers, String colonnes, int entetes) {
        Zone(int de,int a,int vers,String colonnes){this(de,a,vers,colonnes,0);}
    }
    /** {@code zones} vide : onglet identique dans les deux modèles, recopié tel quel. */
    private record Feuille(String ancienne, List<Zone> zones, Map<String,String> controles) {}

    private static final Map<String,Feuille> FEUILLES = new LinkedHashMap<>();
    static {
        FEUILLES.put("ENERGIE", new Feuille("ENERGIE", List.of(
                new Zone(4,11,6,"A>A,B>B,C>C,D>D,E>E,F>G,G>H,H>I,I>J,J>K,K>L,N>O",1),
                new Zone(13,14,15,"A>A,B>B,C>C,D>D",2)),
            Map.of("A9","Consommation Electricité pour le chauffage","A10","Consommation Electricité spécifique",
                   "A11","Consommation d'eau","D4","En MWh PCS","E4","En m3","H4","Emissions GES (TCO2e)","A13","Total - poste fluides")));
        FEUILLES.put("EMISSIONS FUGITIVES", new Feuille("EMISSIONS FUGITIVES", List.of(
                new Zone(4,24,6,"A>A,B>B,C>C,D>D,E>E,F>F,G>G,H>H,I>I,J>J,K>K,L>L",1),
                new Zone(46,47,28,"A>A,B>B,C>C,D>D,E>E",2)),
            Map.of("B4","Description machine","C4","Type de fluide","E4","Quantité fluides (en kg)","F4","Taux de fuite connu ?",
                   "H4","Type de machine","A46","Total - poste énergie")));
        FEUILLES.put("MOBILITE DOM-TRAV", new Feuille("MOBILITE DOM-TRAV", List.of(
                new Zone(6,9,7,"A>A,B>B,C>C,D>D,E>E,F>H,G>I,H>J",2),
                new Zone(10,17,12,"A>A,B>B,C>C,D>D,E>E,F>H,G>I,H>J"),
                new Zone(19,22,21,"A>A,B>B,C>C,D>D,F>H")),
            Map.of("B7","Nb km salariés","C7","Nb km étudiants","A8","Voiture thermique","A9","Voiture électrique",
                   "A10","Moto","A17","Marche à pied","A19","Total - poste mobilité France")));
        FEUILLES.put("BATIMENTS", new Feuille("BATIMENTS", List.of(
                new Zone(6,16,7,"B>A,C>B,D>E,E>F,F>G,G>H,H>J,I>L,J>M,N>Q",1),
                new Zone(23,23,19,"A>A,C>C,D>D",1),
                new Zone(0,11,25,""),
                new Zone(31,59,44,"A>A,B>B,C>C,D>D,E>E,F>F,G>G,I>L,K>N,L>O,M>P",1),
                new Zone(61,62,74,"A>A,B>B,C>C,D>D",2)),
            Map.of("B6","Nom /adresse","C6","Date construction","D6","ACV bâtiment réalisée ?","G6","Surface en m²",
                   "H6","Type de structure","B31","Nombre","A32","Armoire","A59","Autre mobilier en Tonnes","A23","Total - poste bâtiment")));
        FEUILLES.put("PARKINGS", new Feuille("PARKINGS", List.of(),
            Map.of("B6","Nom /adresse","C6","Date construction","H6","Type de structure","A23","Total - poste bâtiment")));
        FEUILLES.put("AUTO", new Feuille("AUTO", List.of(new Zone(7,21,7,"A>A,B>B,C>C,D>D,H>E"),new Zone(23,23,23,"A>A,C>C,D>D",1)),
            Map.of("B6","Modèle / immatriculation","C6","Type véhicule","D6","Nombre de véhicules identiques",
                   "H6","Nombre de kilomètres PAR VOITURE (km/an)")));
        FEUILLES.put("NUMERIQUE", new Feuille("NUMERIQUE", List.of(
                new Zone(8,28,8,"A>A,B>B,C>C,D>D,E>E,F>F,G>G,H>H,I>I",1),
                new Zone(30,31,47,"A>A,B>B,C>C,D>D",2)),
            Map.of("B8","Nombre","C8","Durée d'amortissement","A9","Ecran","A28","Autre numérique en €")));
        FEUILLES.put("AUTRES IMMOB", new Feuille("AUTRES IMMOB", List.of(),
            Map.of("D5","Emissions GES connues ?","A11","Total - poste photovoltaïque","A20","Groupes électrogènes")));
        FEUILLES.put("ACHATS", new Feuille("ACHATS", List.of(
                new Zone(4,12,4,"A>A,B>B,C>C,D>D,E>E,F>F,G>G,H>H,I>I",1),
                new Zone(13,14,20,"A>A,B>B,C>C,D>D,F>F",2),
                new Zone(17,32,24,"A>A,B>B,C>C,D>D,E>E,G>G,H>H",1),
                new Zone(36,36,42,"A>A",1),
                new Zone(37,71,46,"A>A,B>B,C>C,D>D,E>E")),
            Map.of("B4","Nombre","C4","Quantité en Tonnes","D4","Quantité en €","A5","Papier (en nb ramettes de 500 feuilles A4 ou en tonnes)",
                   "A12","Produits pharmaceutiques","A13","Total - poste achats","A17","POSTE ACHATS - TEXTILE","A36","POSTE RESTAURATION",
                   "A71","Total - poste restauration")));
        FEUILLES.put("DECHETS", new Feuille("DECHETS", List.of(),
            Map.of("A5","Ordures ménagères","B4","Quantité (Tonnes)","A11","Total - poste bâtiment")));
    }

    private static Map<String,Map<String,Object>> gabarit;
    /** Libellés du modèle courant et quelques constantes (distances par pays, marquées « n »). */
    private static synchronized Map<String,Map<String,Object>> gabarit() {
        if(gabarit!=null) return gabarit;
        var out=new HashMap<String,Map<String,Object>>();
        try(var in=AncienModeleV12.class.getResourceAsStream("/historique/modele-courant.tsv")) {
            if(in==null) throw new IllegalStateException("Gabarit du modèle courant absent.");
            for(String l:new String(in.readAllBytes(),StandardCharsets.UTF_8).split("\n")) {
                String[] p=l.split("\t",4);
                if(p.length<3) continue;
                Object v=p.length==4&&p[3].strip().equals("n")?new BigDecimal(p[2].strip()):p[2].strip();
                out.computeIfAbsent(p[0],k->new LinkedHashMap<>()).put(p[1],v);
            }
        } catch(IOException e) { throw new UncheckedIOException(e); }
        return gabarit=out;
    }

    static boolean reconnu(Set<String> feuilles) {
        return feuilles.contains("AUTRES DEPLACEMENTS")&&!feuilles.contains("AUTRE MOB FR")&&!feuilles.contains("MOB INTERNATIO");
    }
    static boolean converti(LecteurBilan.Bilan b) {
        return b!=null&&b.avertissements().stream().anyMatch(a->a.startsWith(MARQUEUR));
    }

    private static String col(String adresse){return adresse.replaceAll("\\d","");}
    private static int ligne(String adresse){return Integer.parseInt(adresse.replaceAll("\\D",""));}
    private static boolean texte(Object v,String attendu){
        return v instanceof String s&&normal(s).equals(normal(attendu));
    }
    private static String normal(String s){return LecteurBilan.cle(s.replaceAll("\\(.*?\\)","")).replaceAll("[^A-Z0-9]","");}

    /**
     * Convertit les onglets de l'ancien classeur. {@code anciens} : cellules par onglet (noms normalisés).
     * Renvoie les onglets au format courant, ou une liste vide si la structure n'est pas reconnue.
     */
    static List<LecteurBilan.Poste> convertir(Map<String,List<LecteurBilan.Cellule>> anciens,Map<String,Object> accueil,
                                             List<String> alertes,List<String> erreurs) {
        var out=new ArrayList<LecteurBilan.Poste>();
        for(var e:FEUILLES.entrySet()) {
            var f=e.getValue();
            var cellules=index(anciens.get(f.ancienne()));
            if(cellules==null){erreurs.add(MARQUEUR+" — onglet absent : "+f.ancienne());continue;}
            var faux=f.controles().entrySet().stream().filter(c->!texte(valeur(cellules,c.getKey()),c.getValue())).map(Map.Entry::getKey).sorted().toList();
            if(!faux.isEmpty()){erreurs.add(MARQUEUR+" — onglet "+f.ancienne()+" : structure non reconnue ("+String.join(", ",faux)+") ; onglet non converti.");continue;}
            if(f.zones().isEmpty()){
                var copie=new ArrayList<>(anciens.get(f.ancienne()));
                if(e.getKey().equals("AUTRES IMMOB")) photovoltaique(cellules,copie,alertes);
                out.add(new LecteurBilan.Poste(e.getKey(),copie));
                continue;
            }
            var nouvelles=new LinkedHashMap<String,LecteurBilan.Cellule>();
            gabarit().getOrDefault(e.getKey(),Map.of()).forEach((a,t)->nouvelles.put(a,new LecteurBilan.Cellule(a,t,false)));
            // Lignes de données : le gabarit (issu de classeurs remplis) n'y apporte que le libellé équivalent à l'ancien.
            for(var z:f.zones()) {
                var source=new HashMap<String,String>();
                if(!z.colonnes().isEmpty()) for(String paire:z.colonnes().split(",")){String[] p=paire.split(">");source.put(p[1],p[0]);}
                int fin=z.vers()+z.a()-z.de();
                nouvelles.keySet().removeIf(a->{
                    int r=ligne(a);String c=col(a);
                    if(r<z.vers()+z.entetes()||r>fin||c.length()>1) return false;
                    String sc=source.get(c);
                    Object ancien=sc==null?null:valeur(cellules,sc+(r-z.vers()+z.de()));
                    return !(ancien instanceof String t&&nouvelles.get(a).valeur() instanceof String g&&normal(t).equals(normal(g)));
                });
            }
            var couvertes=new HashSet<String>();
            for(var z:f.zones()) for(String paire:z.colonnes().isEmpty()?new String[0]:z.colonnes().split(",")) {
                String[] p=paire.split(">");
                for(int r=z.de();r<=z.a();r++) {
                    var c=cellules.get(p[0]+r);
                    couvertes.add(p[0]+r);
                    if(c==null) continue;
                    String cible=p[1]+(z.vers()+r-z.de());
                    // Libellé équivalent (« Consommation de Gaz (DJU) ») : le libellé du modèle courant est conservé.
                    var actuel=nouvelles.get(cible);
                    if(actuel!=null&&actuel.valeur() instanceof String t&&c.valeur() instanceof String s&&normal(s).equals(normal(t))) continue;
                    // En-têtes (vérifiés par les contrôles ci-dessus) : libellé du modèle courant.
                    if(r<z.de()+z.entetes()&&actuel!=null&&actuel.valeur() instanceof String) continue;
                    nouvelles.put(cible,new LecteurBilan.Cellule(cible,c.valeur(),c.formule(),c.format()));
                }
            }
            depassement(e.getKey(),cellules,f,erreurs);
            out.add(new LecteurBilan.Poste(e.getKey(),List.copyOf(nouvelles.values())));
        }
        var deplacements=index(anciens.get("AUTRES DEPLACEMENTS"));
        if(deplacements!=null) deplacements(deplacements,accueil,out,alertes,erreurs);
        if(anciens.containsKey("FACTEURS EMISSION")) out.add(new LecteurBilan.Poste("FACTEURS EMISSION",anciens.get("FACTEURS EMISSION")));
        alertes.add(0,MARQUEUR+" : classeur antérieur au modèle 2024, converti onglet par onglet vers la structure actuelle. "
            +"Les données absentes de l'ancien modèle (rénovations, entretiens, réseaux numériques…) restent à compléter.");
        return out;
    }

    /**
     * Ancien photovoltaïque : « Emissions GES connues ? » laissé vide vaut « Non » (formule
     * {@code IF(D7="Oui",E7,H7*B7*25/(C7*1000))}) ; le modèle courant demande Oui ou Non.
     */
    private static void photovoltaique(Map<String,LecteurBilan.Cellule> v,List<LecteurBilan.Cellule> copie,List<String> alertes) {
        for(int r=7;r<=9;r++) {
            Object x=valeur(v,(r==9?"F":"B")+r);
            boolean saisie=x instanceof BigDecimal n&&n.signum()!=0;
            Object d=valeur(v,"D"+r);
            if(!saisie||(d instanceof String t&&!t.isBlank())) continue;
            String a="D"+r;
            copie.removeIf(c->c.adresse().equals(a));
            copie.add(new LecteurBilan.Cellule(a,"Non",false));
            alertes.add(MARQUEUR+" — AUTRES IMMOB!"+a+" : « Emissions GES connues ? » vide, lu « Non » comme dans la formule de l'ancien classeur.");
        }
    }

    /** Lignes d'un tableau au-delà de la capacité du modèle courant : erreur plutôt que perte silencieuse. */
    private static void depassement(String nom,Map<String,LecteurBilan.Cellule> cellules,Feuille f,List<String> erreurs) {
        int[][] tableaux=switch(nom){
            case "EMISSIONS FUGITIVES"->new int[][]{{25,44}};
            case "BATIMENTS"->new int[][]{{17,21}};
            default->new int[0][];
        };
        for(int[] t:tableaux) for(int r=t[0];r<=t[1];r++) for(String c:List.of("B","C","D","E")) {
            var x=cellules.get(c+r);
            if(x!=null&&x.valeur()!=null&&!(x.valeur() instanceof BigDecimal n&&n.signum()==0)&&!x.formule()) {
                erreurs.add(MARQUEUR+" — "+f.ancienne()+"!"+c+r+" : ligne au-delà de la capacité du modèle actuel ; à saisir à la main.");
                return;
            }
        }
    }

    private static Map<String,LecteurBilan.Cellule> index(List<LecteurBilan.Cellule> l) {
        if(l==null) return null;
        var m=new HashMap<String,LecteurBilan.Cellule>();
        l.forEach(c->m.put(c.adresse(),c));
        return m;
    }
    private static Object valeur(Map<String,LecteurBilan.Cellule> m,String a){var c=m.get(a);return c==null?null:c.valeur();}
    private static BigDecimal nombre(Map<String,LecteurBilan.Cellule> m,String a){
        return valeur(m,a) instanceof BigDecimal n?n:null;
    }
    private static BigDecimal ou0(BigDecimal n){return n==null?BigDecimal.ZERO:n;}

    // ---------- AUTRES DEPLACEMENTS -> AUTRE MOB FR + MOB INTERNATIO ----------
    static final BigDecimal TRAINEES_ANCIEN=new BigDecimal("1.7");
    /** Destinations sans traînées de condensation dans le modèle actuel (coefficient 1). */
    static final Set<String> TRAINEES_UN=Set.of("BELGIQUE","LUXEMBOURG","MONACO","PAYSBAS");
    static boolean sansTrainees(Object pays){return pays instanceof String p&&TRAINEES_UN.contains(normal(p));}

    /**
     * Facteurs de l'ancien onglet FACTEURS EMISSION : la mobilité longue distance y forme une seule catégorie
     * (« Avion Allemagne », « Train Belgique »…), répartie en sous-catégories dans le modèle actuel.
     */
    static LecteurBilan.LigneFacteur facteur(LecteurBilan.LigneFacteur f) {
        if(!LecteurBilan.cle(f.categorie()).equals("MOBILITE LONGUE DISTANCE")||f.type()==null) return f;
        String t=f.type().strip();
        String base="MOBILITE LONGUE DISTANCE - ";
        if(t.startsWith("Avion ")) return new LecteurBilan.LigneFacteur(f.adresse(),base+"Avion",t.substring(6).strip(),f.unite(),f.valeur());
        if(t.startsWith("Train France")||t.equals("Autocar"))
            return new LecteurBilan.LigneFacteur(f.adresse(),base+"Train en distance",t,f.unite(),f.valeur());
        if(t.startsWith("Train ")&&!LecteurBilan.cle(t).startsWith("TRAIN INCONNU"))
            return new LecteurBilan.LigneFacteur(f.adresse(),base+"Train en distance",t.substring(6).strip(),f.unite(),f.valeur());
        return f;
    }
    /** Lignes « France » de l'ancien onglet (voitures, trains en France, autocar) et leur ligne dans AUTRE MOB FR. */
    private static final int[][] FRANCE={{6,9},{7,10},{15,12},{16,13},{18,14}};
    /** Trains vers l'étranger et « Inconnu ou autre » : en kilomètres dans l'ancien modèle, sans nombre de trajets. */
    static final int[] TRAINS_ETRANGER={8,9,10,11,12,13,14,17};

    private static void deplacements(Map<String,LecteurBilan.Cellule> v,Map<String,Object> accueil,List<LecteurBilan.Poste> out,
                                     List<String> alertes,List<String> erreurs) {
        var controles=paires("A4","Destination","C4","Professionnel (en km)","D4","Stages (en km)","E4","Etudes à l'étranger (en km)",
            "A6","Voiture thermique","A7","Voiture électrique","A8","Train","B15","France - train régional",
            "B16","France - train grandes lignes","A18","Autocar","A20","Avion");
        var faux=controles.entrySet().stream().filter(c->!texte(valeur(v,c.getKey()),c.getValue())).map(Map.Entry::getKey).sorted().toList();
        if(!faux.isEmpty()||!texte(valeur(v,"C19"),"Nombre départs pros")||!texte(valeur(v,"A135"),"Total - poste mobilité internationale")){
            erreurs.add(MARQUEUR+" — onglet AUTRES DEPLACEMENTS : structure non reconnue"+(faux.isEmpty()?"":" ("+String.join(", ",faux)+")")+".");
            return;
        }
        // AUTRE MOB FR : distances salariés (professionnel) et étudiants (stages + études), en km A/R.
        var fr=new LinkedHashMap<String,LecteurBilan.Cellule>();
        gabarit().getOrDefault("AUTRE MOB FR",Map.of()).forEach((a,t)->fr.put(a,new LecteurBilan.Cellule(a,t,false)));
        BigDecimal totalFrance=BigDecimal.ZERO;
        for(int[] l:FRANCE) {
            int o=l[0],n=l[1];
            BigDecimal pros=nombre(v,"C"+o),etu=ou0(nombre(v,"D"+o)).add(ou0(nombre(v,"E"+o))),fe=nombre(v,"F"+o),eges=nombre(v,"G"+o);
            if(pros!=null&&pros.signum()!=0) poser(fr,"E"+n,pros);
            if(etu.signum()!=0) poser(fr,"G"+n,etu);
            if(fe!=null){
                poser(fr,"H"+n,fe);
                poser(fr,"I"+n,ou0(pros).multiply(fe).movePointLeft(3));
                poser(fr,"J"+n,etu.multiply(fe).movePointLeft(3));
            }
            if(eges!=null){poser(fr,"K"+n,eges);totalFrance=totalFrance.add(eges);}
        }
        poser(fr,"D16",totalFrance);
        out.add(new LecteurBilan.Poste("AUTRE MOB FR",List.copyOf(fr.values())));
        // MOB INTERNATIO : départs en avion par pays (professionnel, stages, études).
        var mi=new LinkedHashMap<String,LecteurBilan.Cellule>();
        var g=gabarit().getOrDefault("MOB INTERNATIO",Map.of());
        g.forEach((a,t)->mi.put(a,new LecteurBilan.Cellule(a,t,false)));
        String[][] entetes={{"I6","Distance moyenne aller simple vol oiseau"},{"J6","EGES moyen avion"},{"K6","EGES moyen avion trainées"},
            {"L6","EGES moyen train nombre"},{"M6","EGES moyen train distance"},{"N6","EGES total"},{"O6","EGES total avec trainées de condensation"}};
        for(var x:entetes) mi.put(x[0],new LecteurBilan.Cellule(x[0],x[1],false));
        var lignesPays=new HashMap<String,Integer>();
        g.forEach((a,t)->{ if(col(a).equals("B")&&ligne(a)>=9&&t instanceof String x) lignesPays.putIfAbsent(normal(x),ligne(a)); });
        BigDecimal avion=BigDecimal.ZERO;
        for(int r=20;r<=134;r++) {
            if(!(valeur(v,"B"+r) instanceof String pays)||pays.isBlank()) continue;
            BigDecimal eges=nombre(v,"G"+r);
            if(eges!=null) avion=avion.add(eges);
            Integer n=lignesPays.get(normal(pays));
            if(n==null){
                if(eges!=null&&eges.signum()>0)
                    alertes.add(MARQUEUR+" — AUTRES DEPLACEMENTS!B"+r+" : destination « "+pays+" » absente du modèle actuel ; non convertie.");
                continue;
            }
            String[][] colonnes={{"C","C"},{"D","E"},{"E","G"}};
            for(var c:colonnes){BigDecimal x=nombre(v,c[0]+r);if(x!=null&&x.signum()!=0)poser(mi,c[1]+n,x);}
            BigDecimal fe=nombre(v,"F"+r);
            // Traînées : coefficient du modèle actuel (1 pour les destinations courtes), l'ancien appliquait 1,7 partout.
            BigDecimal coef=TRAINEES_UN.contains(normal(pays))?BigDecimal.ONE:TRAINEES_ANCIEN;
            if(fe!=null){poser(mi,"J"+n,fe);poser(mi,"K"+n,fe.multiply(coef));}
            if(eges!=null){poser(mi,"N"+n,eges);poser(mi,"O"+n,eges.multiply(coef));}
        }
        out.add(new LecteurBilan.Poste("MOB INTERNATIO",List.copyOf(mi.values())));
        // Secteur unique de l'ancien accueil réparti entre les deux secteurs actuels.
        Object brut=accueil.remove(LecteurBilan.cle("Déplacements professionnels, stages et césures"));
        if(brut instanceof BigDecimal total){
            BigDecimal international=total.subtract(totalFrance);
            accueil.put(LecteurBilan.cle("Autres déplacements France"),totalFrance);
            accueil.put(LecteurBilan.cle("Déplacements internationaux"),international);
            alertes.add(MARQUEUR+" — ACCUEIL : « Déplacements professionnels, stages et césures » ("+FormatHistorique.nombre(total.setScale(3,RoundingMode.HALF_UP))
                +" tCO₂e) réparti entre « Autres déplacements France » ("+FormatHistorique.nombre(totalFrance.setScale(3,RoundingMode.HALF_UP))
                +" tCO₂e : voitures, trains en France, autocar) et « Déplacements internationaux » ("+FormatHistorique.nombre(international.setScale(3,RoundingMode.HALF_UP))
                +" tCO₂e : avion avec traînées ×1,7 et trains vers l'étranger), d'après les lignes de l'onglet AUTRES DEPLACEMENTS.");
        } else erreurs.add(MARQUEUR+" — ACCUEIL : secteur « Déplacements professionnels, stages et césures » absent ou illisible.");
    }
    private static Map<String,String> paires(String... kv){
        var m=new LinkedHashMap<String,String>();
        for(int i=0;i<kv.length;i+=2)m.put(kv[i],kv[i+1]);
        return m;
    }
    private static void poser(Map<String,LecteurBilan.Cellule> m,String a,BigDecimal v){
        BigDecimal x=v.stripTrailingZeros();
        m.put(a,new LecteurBilan.Cellule(a,x.scale()<0?x.setScale(0):x,false));
    }
}

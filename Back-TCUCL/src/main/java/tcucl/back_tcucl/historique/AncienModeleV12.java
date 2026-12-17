package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Classeur de l'ancien modèle (version 1.2, utilisé jusqu'aux bilans 2023-2024) : un onglet « AUTRES DEPLACEMENTS »
 * au lieu de « AUTRE MOB FR » et « MOB INTERNATIO ».
 *
 * <p>Ne contient que les différences de méthode, qu'un recalage par libellés ne peut pas traiter : déplacements en
 * km convertis par pays, secteur unique de l'accueil réparti, photovoltaïque sans réponse, catégories de facteurs.
 * La mise en page des autres onglets est recalée par {@link AlignementModele}.</p>
 */
final class AncienModeleV12 {
    private AncienModeleV12() {}
    static final String MARQUEUR = "Ancien modèle (version 1.2)";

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
     * Convertit l'onglet AUTRES DEPLACEMENTS en AUTRE MOB FR et MOB INTERNATIO (changement de méthode : distances
     * en km, avion par pays) et répartit le secteur de l'ancien accueil. Les autres onglets de l'ancien modèle sont
     * recalés par {@link AlignementModele}, d'après leurs libellés.
     */
    static List<LecteurBilan.Poste> convertir(Map<String,List<LecteurBilan.Cellule>> anciens,Map<String,Object> accueil,
                                             List<String> alertes,List<String> erreurs) {
        var out=new ArrayList<LecteurBilan.Poste>();
        var deplacements=index(anciens.get("AUTRES DEPLACEMENTS"));
        if(deplacements!=null) deplacements(deplacements,accueil,out,alertes,erreurs);
        alertes.add(0,MARQUEUR+" : classeur antérieur au modèle 2024, recalé onglet par onglet sur la structure actuelle d'après ses libellés. "
            +"Les données absentes de l'ancien modèle (rénovations, entretiens, réseaux numériques…) restent à compléter.");
        return out;
    }

    /** Onglet AUTRES IMMOB recalé : règle de l'ancien photovoltaïque. */
    static List<LecteurBilan.Cellule> autresImmobilisations(List<LecteurBilan.Cellule> cellules,List<String> alertes) {
        var copie=new ArrayList<>(cellules);
        photovoltaique(index(cellules),copie,alertes);
        return copie;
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
        AlignementModele.gabarit().getOrDefault("AUTRE MOB FR",Map.of()).forEach((a,t)->fr.put(a,new LecteurBilan.Cellule(a,t,false)));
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
        var g=AlignementModele.gabarit().getOrDefault("MOB INTERNATIO",Map.of());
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

package tcucl.back_tcucl.historique;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Lecture d'un classeur proche du modèle, quelle que soit sa version : chaque onglet est recalé sur la
 * structure du modèle courant d'après ses libellés, et non d'après des adresses fixes.
 *
 * <p>Le modèle est décrit par des fichiers de données, pas par du code :</p>
 * <ul>
 *   <li>{@code modele-courant.tsv} : libellés du modèle courant, par onglet et adresse ;</li>
 *   <li>{@code libelles-complementaires.tsv} : autres libellés acceptés à une adresse (versions antérieures,
 *       reformulations) ;</li>
 *   <li>{@code tableaux.tsv} : lignes des tableaux de saisie (bâtiments, machines…), remplies dans l'ordre.</li>
 * </ul>
 * <p>Une nouvelle version du classeur se règle en ajoutant des libellés, sans modifier ce code. Les
 * correspondances saisies par l'utilisateur à l'aperçu s'ajoutent à ces libellés pour son établissement.</p>
 *
 * <p>Méthode : les lignes sont appariées par une alignement ordonné (les lignes portant les mêmes libellés se
 * correspondent, dans le même ordre) ; les colonnes d'un tableau sont appariées par ses en-têtes. Un onglet
 * dont tous les repères sont à leur place est repris tel quel. Rien n'est deviné en silence : chaque
 * déplacement, libellé approché, libellé attendu absent ou ligne non reprise figure dans le rapport.</p>
 */
public final class AlignementModele {
    private AlignementModele() {}

    /** Libellé accepté à une adresse du modèle courant (dictionnaire ou correspondance de l'utilisateur). */
    public record Libelle(String onglet, String adresse, String libelle) {}
    /** Point du rapport : ONGLET, APPROCHE, ABSENT, NON_REPRIS. */
    public record Ecart(String type, String attendu, String trouve, String adresse, String valeurs) {
        public Ecart(String type,String attendu,String trouve,String adresse){this(type,attendu,trouve,adresse,null);}
    }
    /** statut : CONFORME (repris tel quel), REALIGNE, ABSENT. */
    public record RapportOnglet(String onglet, String source, String statut, int lignesDeplacees,
                                int colonnesDeplacees, List<Ecart> ecarts) {
        @com.fasterxml.jackson.annotation.JsonProperty("aVerifier")
        public boolean aVerifier() {
            return !statut.equals("CONFORME") || ecarts.stream().anyMatch(e -> !e.type().equals("ABSENT"));
        }
    }
    record Resultat(List<LecteurBilan.Poste> postes, List<RapportOnglet> rapport, Set<String> sourcesUtilisees) {}

    /** Colonnes des tableaux du modèle (A à Q) ; au-delà, listes de choix du modèle. */
    static final int COLONNES = 17;
    /** Colonnes examinées dans le classeur lu (tableaux décalés vers la droite). */
    static final int COLONNES_SOURCE = 24;
    private static final int MAX_ECARTS = 25;

    // ------------------------------------------------------------------ dictionnaire
    private static Map<String,Map<String,Object>> gabarit;
    private static Map<String,List<Libelle>> complements;
    private static Map<String,List<int[]>> tableaux;

    private static List<String[]> tsv(String ressource) {
        try(var in=AlignementModele.class.getResourceAsStream(ressource)) {
            if(in==null) throw new IllegalStateException("Ressource absente : "+ressource);
            var out=new ArrayList<String[]>();
            for(String l:new String(in.readAllBytes(),StandardCharsets.UTF_8).split("\n")) {
                if(l.isBlank()||l.startsWith("#")) continue;
                out.add(l.replace("\r","").split("\t",-1));
            }
            return out;
        } catch(IOException e) { throw new UncheckedIOException(e); }
    }
    /** Libellés et constantes (marquées « n ») du modèle courant, par onglet puis adresse. */
    public static synchronized Map<String,Map<String,Object>> gabarit() {
        if(gabarit!=null) return gabarit;
        var out=new HashMap<String,Map<String,Object>>();
        for(String[] p:tsv("/historique/modele-courant.tsv")) {
            if(p.length<3) continue;
            Object v=p.length>=4&&p[3].strip().equals("n")?new BigDecimal(p[2].strip()):p[2].strip();
            out.computeIfAbsent(p[0],k->new LinkedHashMap<>()).put(p[1],v);
        }
        return gabarit=out;
    }
    private static Map<String,List<Libelle>> variante2024;
    /** Variante 2024 du modèle, gérée telle quelle par l'import : un onglet à cette structure n'est pas recalé. */
    private static synchronized Map<String,List<Libelle>> variante2024() {
        if(variante2024!=null) return variante2024;
        var out=new HashMap<String,List<Libelle>>();
        for(String[] p:tsv("/historique/modele-2024.tsv"))
            if(p.length>=3) out.computeIfAbsent(p[0],k->new ArrayList<>()).add(new Libelle(p[0],p[1],p[2].strip()));
        return variante2024=out;
    }
    private static synchronized Map<String,List<Libelle>> complements() {
        if(complements!=null) return complements;
        var out=new HashMap<String,List<Libelle>>();
        for(String[] p:tsv("/historique/libelles-complementaires.tsv"))
            if(p.length>=3) out.computeIfAbsent(p[0],k->new ArrayList<>()).add(new Libelle(p[0],p[1],p[2].strip()));
        return complements=out;
    }
    private static synchronized Map<String,List<int[]>> tableaux() {
        if(tableaux!=null) return tableaux;
        var out=new HashMap<String,List<int[]>>();
        for(String[] p:tsv("/historique/tableaux.tsv"))
            if(p.length>=3) out.computeIfAbsent(p[0],k->new ArrayList<>()).add(new int[]{Integer.parseInt(p[1].strip()),Integer.parseInt(p[2].strip())});
        return tableaux=out;
    }

    // ------------------------------------------------------------------ libellés
    private static final Set<String> MOTS_VIDES=Set.of("DE","DU","LA","LE","LES","EN","ET","D","L","PAR","POUR","AU","AUX","A","UN","UNE","DES");
    static String normal(String s){return LecteurBilan.cle(s.replaceAll("\\(.*?\\)","")).replaceAll("[^A-Z0-9]","");}
    static Set<String> mots(String s){
        var out=new HashSet<String>();
        for(String m:LecteurBilan.cle(s.replaceAll("\\(.*?\\)"," ")).split("[^A-Z0-9]+"))
            if(!m.isEmpty()&&!MOTS_VIDES.contains(m)) out.add(m);
        return out;
    }
    /** 2 : même libellé ; 1 : libellé approché (mêmes mots à 75 %, deux mots au moins) ; 0 : différent. */
    static int niveau(Repere r,Texte t){
        if(t.normal().isEmpty()) return 0;
        for(String a:r.normaux()) if(a.equals(t.normal())) return 2;
        if(r.mots().size()<2||t.mots().size()<2) return 0;
        var inter=new HashSet<>(r.mots()); inter.retainAll(t.mots());
        var union=new HashSet<>(r.mots()); union.addAll(t.mots());
        return inter.size()*4>=union.size()*3?1:0;
    }

    static int ligne(String a){return Integer.parseInt(a.replaceAll("[^0-9]",""));}
    static int colonne(String a){
        int c=0; for(char x:a.replaceAll("[^A-Z]","").toCharArray()) c=c*26+(x-'A'+1);
        return c-1;
    }
    static String lettre(int c){
        var s=new StringBuilder(); c++;
        while(c>0){int r=(c-1)%26;s.insert(0,(char)('A'+r));c=(c-1)/26;}
        return s.toString();
    }
    static String adresse(int l,int c){return lettre(c)+l;}

    /** Repère du modèle : libellé attendu à une adresse (plusieurs formulations acceptées). */
    record Repere(int ligne,int colonne,String texte,List<String> normaux,Set<String> mots,double poids) {}
    /** Texte lu dans le classeur. */
    record Texte(int ligne,int colonne,String brut,String normal,Set<String> mots) {}

    static List<Repere> reperes(String onglet,List<Libelle> utilisateur) {
        var textes=new LinkedHashMap<String,List<String>>();
        gabarit().getOrDefault(onglet,Map.of()).forEach((a,v)->{
            if(v instanceof String s&&!s.isBlank()&&colonne(a)<COLONNES) textes.computeIfAbsent(a,k->new ArrayList<>()).add(s);
        });
        var autres=new ArrayList<>(complements().getOrDefault(onglet,List.of()));
        if(utilisateur!=null) utilisateur.stream().filter(l->l.onglet().equals(onglet)).forEach(autres::add);
        for(var l:autres) if(colonne(l.adresse())<COLONNES) textes.computeIfAbsent(l.adresse(),k->new ArrayList<>()).add(l.libelle());
        var compte=new HashMap<String,Integer>();
        textes.values().forEach(l->compte.merge(normal(l.get(0)),1,Integer::sum));
        var out=new ArrayList<Repere>();
        textes.forEach((a,l)->{
            var normaux=l.stream().map(AlignementModele::normal).filter(n->!n.isEmpty()).distinct().toList();
            if(normaux.isEmpty()) return;
            var mots=new HashSet<String>(); mots.addAll(mots(l.get(0)));
            out.add(new Repere(ligne(a),colonne(a),l.get(0),normaux,mots,1.0/compte.get(normal(l.get(0)))));
        });
        return out;
    }

    // ------------------------------------------------------------------ point d'entrée
    /**
     * Recale les onglets {@code sources} (nom normalisé -> cellules) sur les onglets {@code attendus} du modèle.
     * Les onglets déjà fournis ({@code fournis}, par exemple convertis d'un ancien modèle) ne sont pas cherchés.
     */
    static Resultat aligner(Map<String,List<LecteurBilan.Cellule>> sources,List<String> attendus,Set<String> fournis,
                            List<Libelle> utilisateur,List<String> erreurs) {
        var postes=new ArrayList<LecteurBilan.Poste>();
        var rapport=new ArrayList<RapportOnglet>();
        var utilises=new HashSet<String>();
        for(String onglet:attendus) if(sources.containsKey(onglet)&&!fournis.contains(onglet)) utilises.add(onglet);
        for(String onglet:attendus) {
            if(fournis.contains(onglet)) continue;
            var reperes=reperes(onglet,utilisateur);
            String source=sources.containsKey(onglet)?onglet:identifier(onglet,reperes,sources,attendus,utilises);
            if(source==null) { rapport.add(new RapportOnglet(onglet,null,"ABSENT",0,0,List.of())); continue; }
            utilises.add(source);
            var r=alignerOnglet(onglet,source,sources.get(source),reperes,erreurs);
            postes.add(new LecteurBilan.Poste(onglet,r.cellules()));
            rapport.add(r.rapport());
        }
        return new Resultat(postes,rapport,utilises);
    }

    /** Onglet renommé : celui dont le contenu porte le plus de libellés attendus, sans ambiguïté. */
    private static String identifier(String onglet,List<Repere> reperes,Map<String,List<LecteurBilan.Cellule>> sources,
                                     List<String> attendus,Set<String> utilises) {
        var distincts=new HashSet<String>(); reperes.forEach(r->distincts.add(r.normaux().get(0)));
        if(distincts.size()<5) return null;
        String meilleur=null; double score=0, second=0;
        for(var e:sources.entrySet()) {
            if(utilises.contains(e.getKey())||attendus.contains(e.getKey())) continue;
            var lus=new HashSet<String>();
            for(var c:e.getValue()) if(c.valeur() instanceof String s) lus.add(normal(s));
            long trouves=distincts.stream().filter(lus::contains).count();
            double s=(double)trouves/distincts.size();
            if(s>score){second=score;score=s;meilleur=e.getKey();} else if(s>second) second=s;
        }
        return score>=0.35&&score-second>=0.1?meilleur:null;
    }

    private record Onglet(List<LecteurBilan.Cellule> cellules,RapportOnglet rapport) {}
    /** Appariement d'une ligne du modèle : ligne du classeur, et colonnes des libellés reconnus. */
    record Ancre(int modele,int source,double score,List<int[]> colonnes,List<Ecart> approches) {}

    private static Onglet alignerOnglet(String onglet,String nomSource,List<LecteurBilan.Cellule> cellules,
                                        List<Repere> reperes,List<String> erreurs) {
        var parAdresse=new HashMap<String,LecteurBilan.Cellule>();
        var textes=new ArrayList<Texte>();
        for(var c:cellules) {
            parAdresse.put(c.adresse(),c);
            if(c.valeur() instanceof String s&&colonne(c.adresse())<COLONNES_SOURCE&&!s.isBlank())
                textes.add(new Texte(ligne(c.adresse()),colonne(c.adresse()),s,normal(s),mots(s)));
        }
        var ecarts=new ArrayList<Ecart>();
        if(!nomSource.equals(onglet)) ecarts.add(new Ecart("ONGLET",onglet,nomSource,null));
        var ancres=ancrer(reperes,textes);
        boolean identique=nomSource.equals(onglet)&&ancres.stream().allMatch(a->a.modele()==a.source()
            &&a.colonnes().stream().allMatch(c->c[0]==c[1]));
        if(!identique&&nomSource.equals(onglet)&&variante2024().containsKey(onglet)) {
            var v=variante2024().get(onglet).stream().map(l->new Repere(ligne(l.adresse()),colonne(l.adresse()),l.libelle(),
                List.of(normal(l.libelle())),mots(l.libelle()),1.0)).toList();
            var av=ancrer(v,textes);
            if(av.size()>=3&&av.stream().allMatch(a->a.modele()==a.source()&&a.colonnes().stream().allMatch(c->c[0]==c[1]))
                &&av.stream().mapToInt(a->a.colonnes().size()).sum()*10>=v.size()*9)
                return new Onglet(cellules,new RapportOnglet(onglet,nomSource,"CONFORME",0,0,List.copyOf(ecarts)));
        }
        ancres.forEach(a->a.approches().forEach(e->ajouter(ecarts,e,onglet)));
        if(identique)
            return new Onglet(cellules,new RapportOnglet(onglet,nomSource,"CONFORME",0,0,List.copyOf(ecarts)));

        // ---- colonnes : par tableau, d'après la ligne d'en-tête
        var parLigne=new TreeMap<Integer,List<Repere>>();
        reperes.forEach(r->parLigne.computeIfAbsent(r.ligne(),k->new ArrayList<>()).add(r));
        var entetes=new TreeMap<Integer,Map<Integer,Integer>>();
        var ancreParLigne=new HashMap<Integer,Ancre>(); ancres.forEach(a->ancreParLigne.put(a.modele(),a));
        for(var e:parLigne.entrySet()) {
            long nb=e.getValue().stream().mapToInt(Repere::colonne).distinct().count();
            var a=ancreParLigne.get(e.getKey());
            if(nb<3||a==null) continue;
            var carte=new TreeMap<Integer,Integer>();
            a.colonnes().forEach(c->carte.put(c[0],c[1]));
            // Colonnes sans libellé dans le modèle : décalage de la colonne voisine, si la case d'en-tête lue est vide.
            var avecLibelle=new HashSet<Integer>(); e.getValue().forEach(r->avecLibelle.add(r.colonne()));
            var cibles=new HashSet<>(carte.values());
            for(int c=0;c<COLONNES;c++) {
                if(carte.containsKey(c)||avecLibelle.contains(c)) continue;
                var g=carte.floorEntry(c); var d=carte.ceilingEntry(c);
                var v=g!=null?g:d;
                if(v==null) continue;
                int t=c+(v.getValue()-v.getKey());
                if(t<0||cibles.contains(t)) continue;
                var lu=parAdresse.get(adresse(a.source(),t));
                if(lu!=null&&lu.valeur() instanceof String) continue;
                carte.put(c,t); cibles.add(t);
            }
            entetes.put(e.getKey(),carte);
        }

        // ---- lignes
        var lignes=new TreeMap<Integer,Integer>();
        var lignesModele=new TreeSet<Integer>(); reperes.forEach(r->lignesModele.add(r.ligne()));
        int maxModele=Math.max(lignesModele.isEmpty()?0:lignesModele.last(),
            tableaux().getOrDefault(onglet,List.of()).stream().mapToInt(t->t[1]).max().orElse(0))+5;
        int maxSource=cellules.stream().mapToInt(c->ligne(c.adresse())).max().orElse(0);
        // Ligne remplie : une valeur saisie (pas une formule) dans une colonne de données du tableau.
        java.util.function.IntFunction<TreeSet<Integer>> remplies=lm0->{
            var bloc=entetes.floorEntry(lm0);
            var cibles=bloc==null?null:new HashSet<>(bloc.getValue().values());
            var out=new TreeSet<Integer>();
            for(var c:cellules)
                if(!c.formule()&&!vide(c.valeur())&&(cibles==null?colonne(c.adresse())<COLONNES_SOURCE:cibles.contains(colonne(c.adresse()))))
                    out.add(ligne(c.adresse()));
            return out;
        };
        int precM=0, precS=0;
        var bornes=new ArrayList<int[]>();
        for(var a:ancres) { bornes.add(new int[]{precM,a.modele(),precS,a.source()}); lignes.put(a.modele(),a.source()); precM=a.modele(); precS=a.source(); }
        bornes.add(new int[]{precM,maxModele+1,precS,Math.max(maxSource,precS)+1});
        for(int k=0;k<bornes.size();k++) {
            int[] b=bornes.get(k);
            remplirIntervalle(onglet,b[0],b[1],b[2],b[3],k==0,k==bornes.size()-1&&k>0,lignesModele,remplies.apply(b[0]+1),lignes,erreurs);
        }

        // ---- reconstruction à la structure du modèle
        var sortie=new LinkedHashMap<String,LecteurBilan.Cellule>();
        gabarit().getOrDefault(onglet,Map.of()).forEach((a,v)->sortie.put(a,new LecteurBilan.Cellule(a,v,false)));
        var reconnues=new HashSet<String>();
        for(var a:ancres) for(int[] c:a.colonnes()) reconnues.add(adresse(a.source(),c[1]));
        var reprises=new HashSet<String>();
        int deplacees=0; var colonnesDeplacees=new HashSet<Integer>();
        for(var l:lignes.entrySet()) {
            int lm=l.getKey(), ls=l.getValue();
            if(lm!=ls) deplacees++;
            var bloc=entetes.floorEntry(lm);
            var a=ancreParLigne.get(lm);
            Map<Integer,Integer> carte=bloc==null?Map.of():bloc.getValue();
            // Ligne d'un tableau : colonnes des en-têtes ; ligne isolée (total, titre) : décalage de ses propres libellés.
            Integer decalage=null;
            if(a!=null&&!a.colonnes().isEmpty()) {
                boolean tableau=bloc!=null&&a.colonnes().stream().allMatch(c->Objects.equals(bloc.getValue().get(c[0]),c[1]));
                if(!tableau) decalage=mode(a.colonnes());
            }
            for(int c=0;c<COLONNES;c++) {
                Integer cs=decalage!=null?Integer.valueOf(c+decalage):bloc!=null?carte.get(c):Integer.valueOf(c);
                if(cs==null||cs<0) continue;
                String as=adresse(ls,cs), am=adresse(lm,c);
                var x=parAdresse.get(as);
                if(x==null) continue;
                reprises.add(as);
                if(cs!=c) colonnesDeplacees.add(c);
                // Libellé reconnu : formulation du modèle courant ; donnée : valeur lue.
                if(reconnues.contains(as)&&sortie.get(am)!=null&&sortie.get(am).valeur() instanceof String) continue;
                sortie.put(am,new LecteurBilan.Cellule(am,x.valeur(),x.formule(),x.format()));
            }
        }
        // ---- rapport : attendus absents, données non reprises
        for(var r:reperes)
            if(r.colonne()<=1&&!ancreParLigne.containsKey(r.ligne())&&!entetes.containsKey(r.ligne())
                &&!Set.of("AIDEALASAISIE","","ACCUEIL","SUIVANT","INCERTITUDE").contains(r.normaux().get(0)))
                ajouter(ecarts,new Ecart("ABSENT",r.texte(),null,adresse(r.ligne(),r.colonne())),onglet);
        // Zone des tableaux lus : entre la première et la dernière colonne reprise (les listes de choix à droite sont ignorées).
        int cmin=reprises.stream().mapToInt(AlignementModele::colonne).min().orElse(0);
        int cmax=reprises.stream().mapToInt(AlignementModele::colonne).max().orElse(COLONNES-1);
        var nonReprises=new TreeMap<Integer,List<LecteurBilan.Cellule>>();
        for(var c:cellules) {
            int col=colonne(c.adresse());
            if(reprises.contains(c.adresse())||c.formule()||vide(c.valeur())||col<cmin||col>cmax) continue;
            if(c.valeur() instanceof String s&&textes.stream().anyMatch(t->t.ligne()==ligne(c.adresse())&&t.colonne()==colonne(c.adresse())
                &&reperes.stream().anyMatch(r->niveau(r,t)>0))) continue;
            nonReprises.computeIfAbsent(ligne(c.adresse()),k->new ArrayList<>()).add(c);
        }
        // Ligne non reprise : un nombre saisi, ou plusieurs textes (un libellé seul, « Machine 21 », n'est pas une donnée).
        nonReprises.values().removeIf(cs->cs.stream().noneMatch(c->c.valeur() instanceof BigDecimal)
            &&cs.stream().filter(c->c.valeur() instanceof String).count()<2);
        nonReprises.forEach((l,cs)->{
            String ligneLue=textes.stream().filter(t->t.ligne()==l).min(Comparator.comparingInt(Texte::colonne)).map(Texte::brut).orElse("");
            String valeurs=cs.stream().map(c->c.valeur() instanceof BigDecimal n?n.stripTrailingZeros().toPlainString():String.valueOf(c.valeur()))
                .filter(v->!v.equals(ligneLue)).limit(3).reduce((x,y)->x+", "+y).orElse("");
            String adresses=cs.stream().map(LecteurBilan.Cellule::adresse).limit(4).reduce((x,y)->x+", "+y).orElse("");
            ajouter(ecarts,new Ecart("NON_REPRIS",null,ligneLue.isEmpty()?valeurs:ligneLue,nomSource+"!"+adresses,valeurs),onglet);
        });
        return new Onglet(List.copyOf(sortie.values()),new RapportOnglet(onglet,nomSource,"REALIGNE",deplacees,colonnesDeplacees.size(),List.copyOf(ecarts)));
    }

    private static void ajouter(List<Ecart> ecarts,Ecart e,String onglet){
        long n=ecarts.stream().filter(x->x.type().equals(e.type())).count();
        if(n<MAX_ECARTS) ecarts.add(e);
    }
    private static boolean vide(Object v){
        return v==null||v instanceof String s&&s.isBlank()||v instanceof BigDecimal n&&n.signum()==0;
    }
    private static int mode(List<int[]> colonnes){
        var compte=new HashMap<Integer,Integer>();
        colonnes.forEach(c->compte.merge(c[1]-c[0],1,Integer::sum));
        return compte.entrySet().stream().max(Map.Entry.<Integer,Integer>comparingByValue().thenComparing(e->-Math.abs(e.getKey()))).get().getKey();
    }

    /**
     * Lignes entre deux ancres : les lignes d'un tableau de saisie reçoivent, dans l'ordre, les lignes remplies du
     * classeur ; ailleurs, correspondance ligne à ligne depuis l'ancre (vers le haut avant la première ancre).
     */
    private static void remplirIntervalle(String onglet,int m0,int m1,int s0,int s1,boolean avantPremiere,boolean apresDerniere,Set<Integer> lignesModele,
                                          TreeSet<Integer> occupees,Map<Integer,Integer> lignes,List<String> erreurs) {
        if(m1<=m0+1) return;
        var libres=new ArrayList<Integer>();
        for(int l=m0+1;l<m1;l++) if(!lignesModele.contains(l)) libres.add(l);
        var tableau=tableaux().getOrDefault(onglet,List.of()).stream()
            .filter(t->t[0]>m0&&t[1]<m1).findFirst().orElse(null);
        if(tableau!=null) {
            var cases=new ArrayList<Integer>();
            for(int l=tableau[0];l<=tableau[1];l++) if(!lignesModele.contains(l)) cases.add(l);
            var remplies=s1-1>=s0+1?new ArrayList<>(occupees.subSet(s0+1,true,s1-1,true)):new ArrayList<Integer>();
            for(int i=0;i<remplies.size();i++) {
                if(i<cases.size()) lignes.put(cases.get(i),remplies.get(i));
                else { erreurs.add(onglet+" : ligne "+remplies.get(i)+" du classeur au-delà des "+cases.size()
                        +" lignes du tableau du modèle actuel ; à saisir à la main."); break; }
            }
            return;
        }
        if(avantPremiere) {
            for(int i=0;i<libres.size();i++) {
                int lm=libres.get(libres.size()-1-i), ls=s1-(m1-lm);
                if(ls>s0&&ls>0) lignes.put(lm,ls);
            }
        } else if(m1-m0==s1-s0||apresDerniere) {
            // Même nombre de lignes entre les deux repères : correspondance ligne à ligne.
            for(int l:libres) { int ls=s0+(l-m0); if(ls<s1) lignes.put(l,ls); }
        }
    }

    /** Alignement ordonné des lignes du modèle et du classeur, pondéré par la rareté des libellés. */
    static List<Ancre> ancrer(List<Repere> reperes,List<Texte> textes) {
        var lm=new TreeMap<Integer,List<Repere>>(); reperes.forEach(r->lm.computeIfAbsent(r.ligne(),k->new ArrayList<>()).add(r));
        var ls=new TreeMap<Integer,List<Texte>>(); textes.forEach(t->ls.computeIfAbsent(t.ligne(),k->new ArrayList<>()).add(t));
        var m=new ArrayList<>(lm.keySet()); var s=new ArrayList<>(ls.keySet());
        int n=m.size(), p=s.size();
        double[][] dp=new double[n+1][p+1];
        double[][] sc=new double[n][p];
        for(int i=0;i<n;i++) for(int j=0;j<p;j++) sc[i][j]=score(lm.get(m.get(i)),ls.get(s.get(j)));
        for(int i=1;i<=n;i++) for(int j=1;j<=p;j++) {
            double v=Math.max(dp[i-1][j],dp[i][j-1]);
            if(sc[i-1][j-1]>0) v=Math.max(v,dp[i-1][j-1]+sc[i-1][j-1]);
            dp[i][j]=v;
        }
        var out=new ArrayList<Ancre>();
        int i=n,j=p;
        while(i>0&&j>0) {
            if(sc[i-1][j-1]>0&&Math.abs(dp[i][j]-(dp[i-1][j-1]+sc[i-1][j-1]))<1e-12) {
                out.add(ancre(m.get(i-1),s.get(j-1),lm.get(m.get(i-1)),ls.get(s.get(j-1)),sc[i-1][j-1])); i--; j--;
            } else if(Math.abs(dp[i][j]-dp[i-1][j])<1e-12) i--; else j--;
        }
        Collections.reverse(out);
        return out;
    }
    private static double score(List<Repere> rs,List<Texte> ts) {
        double total=0;
        for(var r:rs) {
            double best=0;
            for(var t:ts) {
                int niv=niveau(r,t);
                if(niv==0) continue;
                double v=r.poids()*(niv==2?1:0.6)*(t.colonne()==r.colonne()?1.5:1);
                best=Math.max(best,v);
            }
            total+=best;
        }
        return total;
    }
    private static Ancre ancre(int lm,int lsrc,List<Repere> rs,List<Texte> ts,double score) {
        var colonnes=new ArrayList<int[]>(); var approches=new ArrayList<Ecart>();
        var prises=new HashSet<Integer>(); var faits=new HashSet<Repere>();
        // Libellés identiques : appariés dans l'ordre des colonnes (deux « Incertitude » restent dans l'ordre).
        var parTexte=new LinkedHashMap<String,List<Repere>>();
        rs.stream().sorted(Comparator.comparingInt(Repere::colonne)).forEach(r->parTexte.computeIfAbsent(r.normaux().get(0),k->new ArrayList<>()).add(r));
        for(var groupe:parTexte.values()) {
            var lus=ts.stream().filter(t->niveau(groupe.get(0),t)==2).sorted(Comparator.comparingInt(Texte::colonne)).toList();
            for(int k=0;k<Math.min(groupe.size(),lus.size());k++) {
                if(prises.contains(lus.get(k).colonne())) continue;
                prises.add(lus.get(k).colonne()); faits.add(groupe.get(k));
                colonnes.add(new int[]{groupe.get(k).colonne(),lus.get(k).colonne()});
            }
        }
        // Libellés approchés : texte restant le plus proche.
        for(var r:rs) {
            if(faits.contains(r)) continue;
            Texte meilleur=null;
            for(var t:ts) {
                if(prises.contains(t.colonne())||niveau(r,t)!=1) continue;
                if(meilleur==null||Math.abs(t.colonne()-r.colonne())<Math.abs(meilleur.colonne()-r.colonne())) meilleur=t;
            }
            if(meilleur==null) continue;
            prises.add(meilleur.colonne());
            colonnes.add(new int[]{r.colonne(),meilleur.colonne()});
            approches.add(new Ecart("APPROCHE",r.texte(),meilleur.brut(),adresse(lsrc,meilleur.colonne())));
        }
        colonnes.sort(Comparator.comparingInt(c->c[0]));
        return new Ancre(lm,lsrc,score,colonnes,approches);
    }
}

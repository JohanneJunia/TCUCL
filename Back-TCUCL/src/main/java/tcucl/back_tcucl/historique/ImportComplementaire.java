package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import tcucl.back_tcucl.entity.onglet.dechet.enums.EnumDechet_Traitement;
import tcucl.back_tcucl.entity.onglet.energie.enums.EnumEnergie_NomReseauVille;

/** Correspondances explicites : aucune adresse ou colonne SQL n'est fournie par le client. */
final class ImportComplementaire {
    private record Mapping(String feuille, String cellule, String libelle, String enteteCellule, String entete,
                           String unite, String table, String colonne, String filtre, boolean entier) {
        String cle() { return (feuille.equals("ACHATS")&&enteteCellule.equals("B26")?"ACHATS_V2":feuille)+"!"+cellule; }
        JournalImportHistorique.Cible cible() { return new JournalImportHistorique.Cible(table,colonne,filtre); }
    }
    private static final String ANNEE = "annee_id=?";
    private static final List<Mapping> MAPPINGS = mappings();

    private static List<Mapping> mappings() {
        var m = new ArrayList<Mapping>();
        for (int i=0;i<2;i++) {
            String col=i==0?"B":"C", personne=i==0?"salarie":"etudiant";
            m.add(new Mapping("MOBILITE DOM-TRAV",col+"28","Nombre de jours de déplacement",col+"26",
                    i==0?"Salariés":"Etudiants","jours/an","mobilite_domicile_travail_onglet",
                    "nb_jours_deplacement_"+personne,ANNEE,true));
        }
        String[] labels={"Voiture thermique","Voiture électrique","Avion","France - train régional","France - train grandes lignes","Autocar"};
        String[] types={"voiture_thermique","voiture_electrique","avion","france_train_regional","france_train_grandes_lignes","autocar"};
        for(int i=0;i<labels.length;i++) for(int j=0;j<4;j++) {
            String col="DEFG".substring(j,j+1);
            boolean nombre=j%2==0;
            m.add(new Mapping("AUTRE MOB FR",col+(9+i),labels[i],col+"8",
                    nombre?"Nombre d'aller simple":"Distance totale (A/R)",nombre?"trajets":"km",
                    "autre_mob_fr_onglet",(j<2?"salarie":"etudiant")+(nombre?"_nb_aller_simple_":"_distance_totale_")+types[i],ANNEE,false));
        }
        String[] textile={"Chemise","Polaire","Pull acrylique","Pull coton","T-shirt polyester","Jean","Sweat","Veste / Anorak","Manteau","Chaussure"};
        String[] champs={"chemise","polaire","pull_acrylique","pull_coton","t_shirt_polyester","jean","sweat","veste_anorak","manteau","chaussure"};
        for(int i=0;i<textile.length;i++)
            m.add(new Mapping("ACHATS","B"+(20+i),textile[i],"B19","Nombre","articles","achat_textile",
                    champs[i]+"_nb","id in (select achat_textile_id from achat_onglet where annee_id=?)",true));
        for(int i=0;i<textile.length;i++)
            m.add(new Mapping("ACHATS","B"+(27+i),textile[i],"B26","Nombre","articles","achat_textile",
                    champs[i]+"_nb","id in (select achat_textile_id from achat_onglet where annee_id=?)",true));
        m.add(new Mapping("NUMERIQUE","B41","Part du trafic France / Etranger","C41",
                "par défaut, 55% mais vous pouvez changer la valeur","fraction (0–1)","numerique_onglet","part_trafic_france_etranger",ANNEE,false));
        return List.copyOf(m);
    }
    private static final String[] DECHETS={"ordures_menageres","cartons","verre","metaux","textile"};
    private static final String[] LABELS_DECHETS={"Ordures ménagères","Cartons","Verre","Métaux","Textile"};
    private static final Map<String,JournalImportHistorique.Cible> PAIRES = paires();
    private static Map<String,JournalImportHistorique.Cible> paires() {
        var m=new LinkedHashMap<String,JournalImportHistorique.Cible>();
        for(String d:DECHETS) {
            String filtre="id in (select "+d+"_id from dechet_onglet where annee_id=?)";
            m.put("DECHETS:"+d+":Q",new JournalImportHistorique.Cible("dechet","quantite_tonne",filtre));
            m.put("DECHETS:"+d+":U",new JournalImportHistorique.Cible("dechet","valeur_enum_traitement",filtre));
        }
        for(String e:List.of("gaz","fioul","bois","reseau_ville")) {
            m.put("ENERGIE:"+e+":Q",new JournalImportHistorique.Cible("energie_onglet","conso_"+e,ANNEE));
            m.put("ENERGIE:"+e+":U",new JournalImportHistorique.Cible("energie_onglet",
                    "valeur_enum_energie_"+(e.equals("reseau_ville")?e:"unite_"+e),ANNEE));
        }
        return Map.copyOf(m);
    }
    static JournalImportHistorique.Cible cible(String cle) {
        if(PAIRES.containsKey(cle)) return PAIRES.get(cle);
        return MAPPINGS.stream().filter(m->m.cle().equals(cle)).findFirst().map(Mapping::cible).orElse(null);
    }
    static String groupe(String cle) {
        return PAIRES.containsKey(cle)?cle.substring(0,cle.length()-2):cle;
    }
    static void comparer(JdbcTemplate db,long id, LecteurBilan.Bilan b,boolean verrouiller,List<ChampsHistoriques.Champ> out) {
        var feuilles=new HashMap<String,Map<String,Object>>();
        for(var p:b.postes()) {
            var v=new HashMap<String,Object>(); p.cellules().forEach(c->v.put(c.adresse(),c.valeur())); feuilles.put(p.nom(),v);
        }
        for(var m:MAPPINGS) {
            var v=feuilles.getOrDefault(m.feuille,Map.of());
            String cellule=m.cellule,entete=m.enteteCellule;
            if(m.feuille.equals("ACHATS")){
                var shift=FormatHistorique.decalage(v,Map.of("B19","Nombre","A20","Chemise"));
                if(shift.isEmpty())continue;
                // Garder une clé de journal stable pour les deux modèles existants.
                boolean moderne=shift.getAsInt()!=0;
                if(moderne!=m.enteteCellule.equals("B26"))continue;
                int delta=shift.getAsInt()-(moderne?7:0);
                cellule="B"+(Integer.parseInt(m.cellule.substring(1))+delta);
                entete="B"+(Integer.parseInt(m.enteteCellule.substring(1))+delta);
            }
            Object x=v.get(cellule);
            if(x==null) continue;
            if (!egal(v.get("A"+cellule.substring(1)),m.libelle)||!egal(v.get(entete),m.entete)
                    || !(x instanceof BigDecimal n)||!valide(n,m.entier)
                    || (m.entier && m.feuille.equals("MOBILITE DOM-TRAV") && n.compareTo(BigDecimal.valueOf(366))>0)
                    || (m.feuille.equals("NUMERIQUE")&&n.compareTo(BigDecimal.ONE)>0)) {
                b.avertissements().add(m.cle()+" : donnée, libellé ou unité incompatible, conservée dans le classeur uniquement.");
                continue;
            }
            ajouter(db,id,b,verrouiller,out,m.cle(),m.feuille+"!"+cellule+" — "+m.libelle,m.unite,n,m.cible());
        }
        var d=feuilles.getOrDefault("DECHETS",Map.of());
        for(int i=0;i<DECHETS.length;i++) {
            int r=i+5; Object x=d.get("B"+r);
            if(x==null) continue;
            var traitement=Arrays.stream(EnumDechet_Traitement.values()).filter(t->egal(d.get("C"+r),t.getLibelle())).findFirst();
            if(!(x instanceof BigDecimal n)||!valide(n,false)||traitement.isEmpty()||!egal(d.get("A"+r),LABELS_DECHETS[i])
                    ||!egal(d.get("B4"),"Quantité (Tonnes)")||!egal(d.get("C4"),"Type de traitement")) {
                b.avertissements().add("DECHETS!B"+r+" : quantité ou traitement non reconnu, ligne non transférée."); continue;
            }
            paire(db,id,b,verrouiller,out,"DECHETS:"+DECHETS[i],"DECHETS!B"+r+" — "+LABELS_DECHETS[i],
                    "t",n,traitement.get().getCode(),"traitement : "+traitement.get().getLibelle());
        }
        var e=feuilles.getOrDefault("ENERGIE",Map.of());
        combustible(db,id,b,verrouiller,out,e,7,"gaz","Consommation de Gaz",List.of("D","E"));
        combustible(db,id,b,verrouiller,out,e,8,"fioul","Consommation de Fioul",List.of("C","D","E"));
        combustible(db,id,b,verrouiller,out,e,9,"bois","Consommation de Bois",List.of("C","D"));
        if(e.get("D10")!=null) {
            var reseau=Arrays.stream(EnumEnergie_NomReseauVille.values()).filter(t->egal(e.get("B10"),t.name())).findFirst();
            if(e.get("D10") instanceof BigDecimal n && valide(n,false) && reseau.isPresent()
                    && egal(e.get("A10"),"Consommation de Réseau de chaleur urbain") && egal(e.get("D6"),"En MWh PCS"))
                paire(db,id,b,verrouiller,out,"ENERGIE:reseau_ville","ENERGIE!D10 — Réseau de chaleur","MWh PCS",n,
                        reseau.get().getCode(),"réseau : "+reseau.get().name());
            else b.avertissements().add("ENERGIE!D10 : réseau ou unité non reconnu.");
        }

    }
    private static void combustible(JdbcTemplate db,long id,LecteurBilan.Bilan b,boolean lock,List<ChampsHistoriques.Champ> out,
                                     Map<String,Object> e,int r,String cle,String label,List<String> colonnes) {
        var presentes=List.of("C","D","E").stream().filter(c->e.get(c+r)!=null).toList();
        if(presentes.isEmpty()) return;
        if(presentes.size()!=1||!colonnes.contains(presentes.get(0))||!egal(e.get("A"+r),label)) {
            b.avertissements().add("ENERGIE!A"+r+" : plusieurs unités ou unité non prise en charge, consommation non transférée.");return;
        }
        String c=presentes.get(0); String unite=switch(c){case "C"->"Tonnes";case "D"->"MWh PCS";default->"m3";};
        if(!(e.get(c+r) instanceof BigDecimal n)||!valide(n,false)||!egal(e.get(c+"6"),"En "+unite)) {
            b.avertissements().add("ENERGIE!"+c+r+" : quantité ou unité invalide.");return;
        }
        paire(db,id,b,lock,out,"ENERGIE:"+cle,"ENERGIE!"+c+r+" — "+label,unite,n,colonnes.indexOf(c),"unité : "+unite);
    }
    private static boolean egal(Object x,String label){return x instanceof String s&&LecteurBilan.cle(s).equals(LecteurBilan.cle(label));}
    private static boolean valide(BigDecimal n,boolean entier) {
        return n.signum()>=0&&Float.isFinite(n.floatValue())&&(!entier||(n.stripTrailingZeros().scale()<=0&&n.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE))<=0));
    }
    private static void paire(JdbcTemplate db,long id,LecteurBilan.Bilan b,boolean lock,List<ChampsHistoriques.Champ> out,
                              String cle,String source,String unite,BigDecimal n,int code,String libelle) {
        ajouter(db,id,b,lock,out,cle+":Q",source,unite,n,PAIRES.get(cle+":Q"));
        ajouter(db,id,b,lock,out,cle+":U",source+" — "+libelle,"code métier",BigDecimal.valueOf(code),PAIRES.get(cle+":U"));
    }
    private static void ajouter(JdbcTemplate db,long id,LecteurBilan.Bilan b,boolean lock,List<ChampsHistoriques.Champ> out,
                                String cle,String source,String unite,BigDecimal n,JournalImportHistorique.Cible cible) {
        if(id==0) {out.add(new ChampsHistoriques.Champ(cle,source,unite,null,n));return;}
        var lignes=cible.lire(db,id,lock);
        if(lignes.size()!=1) {b.erreurs().add(source+" : cible métier absente ou ambiguë.");return;}
        out.add(new ChampsHistoriques.Champ(cle,source,unite,lignes.get(0).valeur(),n));
    }
}

package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;

/** Les dépendances (méthode, quantité, durée, indicateur) sont journalisées en groupe. */
final class ImportScalairesComplexes {
    private static final String REST="achat_restauration", IMM="autre_immobilisation_onglet", NUM="numerique_onglet";
    private static final String[] ALIMENTS={"boeuf_agneau_mouton","poulet","cafe","chocolat","beurre","viandes_moyenne","produits_sucres_moyenne","poissons_moyenne","fromages_moyenne","oleagineux_moyenne","matieres_grasses_moyenne","boissons_moyenne","oeufs","cereales_moyenne","legumes_moyenne","fruits_moyenne","legumineuse_moyenne"};
    private static final String[] LABELS={"Bœuf/agneau / mouton","Poulet","Café","Chocolat","Beurre","Viandes - moyenne","Produits sucrés - moyenne","Poissons - moyenne","Fromages - moyenne","Oléagineux - moyenne","Matières grasses - moyenne","Boissons - moyenne","Œufs","Céréales - moyenne","Légumes - moyenne","Fruits - moyenne","Légumineuse - moyenne"};
    private static final String[] REPAS={"dominante_animale_boeuf","dominante_animale_poulet","dominante_vegetale_boeuf","dominante_vegetale_poulet","dominante_classique_boeuf","dominante_classique_poulet","repas_moyen","repas_vegetarien"};
    private static final String[] MACHINES={"groupes_electrogenes","moteur_electrique","autres_machines_kg","autres_machines_eur"};
    private static final Map<String,JournalImportHistorique.Cible> CIBLES=cibles();
    private static Map<String,JournalImportHistorique.Cible> cibles(){
        var m=new HashMap<String,JournalImportHistorique.Cible>();
        var filtre="id in (select achat_restauration_id from achat_onglet where annee_id=?)";
        for(String c:colonnesRestauration())m.put("REST:"+c,new JournalImportHistorique.Cible(REST,c,filtre));
        for(String c:List.of("trafic_cloud_utilisateur","trafic_tip_utilisateur","use_method_simplifiee"))
            m.put("TRAFIC:"+c,new JournalImportHistorique.Cible(NUM,c,"annee_id=?",c.startsWith("use_")));
        for(String p:List.of("installation_complete","panneaux","onduleur")){
            var fields=p.equals("installation_complete")?List.of("emission_de_ges","is_emissiongesconnues"):
                List.of("emission_de_ges","is_emissiongesconnues","puissance_totale","duree_de_vie");
            for(String c:fields)m.put("PV:"+p+"_"+c,new JournalImportHistorique.Cible(IMM,p+"_"+c,"annee_id=?",c.startsWith("is_")));
        }
        m.put("PV_CABLAGE:valeur",new JournalImportHistorique.Cible(IMM,"cablage_et_structure_emission_de_ges","annee_id=?"));
        m.put("PV_CABLAGE:connu",new JournalImportHistorique.Cible(IMM,"cablage_et_structure_is_emissiongesconnues","annee_id=?",true));
        for(String p:MACHINES)for(String c:List.of("nombre","poids_du_produit","duree_amortissement","is_emission_connue","emission_reelle"))
            m.put("MACHINE_"+p+":"+c,new JournalImportHistorique.Cible(IMM,p+"_"+c,"annee_id=?",c.startsWith("is_")));
        return Map.copyOf(m);
    }
    private static List<String> colonnesRestauration(){
        var c=new ArrayList<String>();c.add("enum_valeur_methode");
        c.add("methode_rapide_nombre_personnes_servies_regime_classique");c.add("methode_rapide_nombre_personnes_servies_regime_flexitarien");
        for(String r:REPAS)c.add("nombre_repas_servis_"+r);
        for(String a:ALIMENTS)c.add(a+"_tonnes");
        return c;
    }
    static JournalImportHistorique.Cible cible(String cle){return CIBLES.get(cle);}
    private static boolean eq(Object o,String s){return o instanceof String x&&LecteurBilan.cle(x).replace("Œ","OE").equals(LecteurBilan.cle(s).replace("Œ","OE"));}
    private static boolean num(Object o,boolean entier){
        return o instanceof BigDecimal n&&n.signum()>=0&&Float.isFinite(n.floatValue())&&(!entier||n.stripTrailingZeros().scale()<=0&&n.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE))<=0);
    }
    private static boolean nonzero(Object o){return o!=null&&(!(o instanceof BigDecimal n)||n.signum()!=0);}
    private static BigDecimal n(Object o){return o==null?BigDecimal.ZERO:(BigDecimal)o;}
    private static boolean present(Map<String,Object> v,int r,String cols){for(char c:cols.toCharArray())if(nonzero(v.get(""+c+r)))return true;return false;}
    private static void add(JdbcTemplate db,long id,LecteurBilan.Bilan b,boolean lock,List<ChampsHistoriques.Champ> out,String cle,String source,String unit,BigDecimal value){
        var c=CIBLES.get(cle);
        if(id==0){out.add(new ChampsHistoriques.Champ(cle,source,unit,null,value));return;}
        var rows=c.lire(db,id,lock);
        if(rows.size()!=1){b.erreurs().add(source+" : cible absente ou ambiguë.");return;}
        out.add(new ChampsHistoriques.Champ(cle,source,unit,rows.get(0).valeur(),value));
    }
    static void comparer(JdbcTemplate db,long id,LecteurBilan.Bilan b,boolean lock,List<ChampsHistoriques.Champ> out){
        for(var p:b.postes()){
            var v=new HashMap<String,Object>();p.cellules().forEach(c->v.put(c.adresse(),c.valeur()));
            switch(p.nom()){
                case "ACHATS" -> restauration(db,id,b,lock,out,v);
                case "NUMERIQUE" -> trafic(db,id,b,lock,out,v);
                case "AUTRES IMMOB" -> immobilisations(db,id,b,lock,out,v);
            }
        }
    }
    private static void restauration(JdbcTemplate db,long id,LecteurBilan.Bilan b,boolean lock,List<ChampsHistoriques.Champ> out,Map<String,Object> v){
        var position=FormatHistorique.decalage(v,Map.of("B40","Nombre","B44","Nombre de repas","B54","Poids en tonnes"));
        int decalage=position.orElse(0);
        if(position.isEmpty()&&v.values().stream().anyMatch(x->eq(x,"POSTE RESTAURATION"))){
            b.avertissements().add("ACHATS : en-têtes de restauration absents ou ambigus ; aucun transfert.");return;
        }
        var actifs=new TreeSet<Integer>();
        for(int r=41;r<=71;r++)if(r!=43&&r!=44&&r!=53&&r!=54&&nonzero(v.get("B"+(r+decalage))))actifs.add(r<=42?0:r<=52?1:2);
        if(actifs.isEmpty())return;
        if(actifs.size()!=1){b.avertissements().add("ACHATS!B41 : plusieurs méthodes de restauration renseignées ; aucun transfert.");return;}
        int methode=actifs.first();
        var cols=colonnesRestauration();
        var valeurs=new LinkedHashMap<String,BigDecimal>();valeurs.put(cols.get(0),BigDecimal.valueOf(methode));
        for(int k=0;k<27;k++){
            int r=(k<2?41+k:k<10?45+k-2:55+k-10)+decalage;
            int m=k<2?0:k<10?1:2;
            String label=k<2?"Méthode rapide = nombre de personnes servies - régime "+(k==0?"classique":"flexitarien"):
                k<10?"Nombre de repas servis - "+REPAS[k-2].replace('_',' '):LABELS[k-10];
            Object x=v.get("B"+r);
            if(m==methode&&(!eq(v.get("A"+r),label)||!eq(v.get("B"+((m==0?40:m==1?44:54)+decalage)),m==0?"Nombre":m==1?"Nombre de repas":"Poids en tonnes")||(x!=null&&!num(x,m<2)))){
                b.avertissements().add("ACHATS!B"+r+" : libellé ou quantité de restauration invalide ; groupe non transféré.");return;
            }
            valeurs.put(cols.get(k+1),m==methode?n(x):BigDecimal.ZERO);
        }
        valeurs.forEach((c,x)->add(db,id,b,lock,out,"REST:"+c,"ACHATS — "+c,c.endsWith("_tonnes")?"t":c.equals("enum_valeur_methode")?"code méthode":"nombre",x));
    }
    private static void trafic(JdbcTemplate db,long id,LecteurBilan.Bilan b,boolean lock,List<ChampsHistoriques.Champ> out,Map<String,Object> v){
        Object cloud=v.get("B38"),tip=v.get("B39");
        if(!nonzero(cloud)&&!nonzero(tip))return;
        if(!eq(v.get("A38"),"Trafic cloud utilisateur (Gb)")||!eq(v.get("A39"),"Ou à défaut TIP utilisateur (Gb)")
            ||!eq(v.get("C38"),"Gigaoctets")||!eq(v.get("C39"),"Gigaoctets")
            ||(cloud!=null&&!num(cloud,false))||(tip!=null&&!num(tip,false))||(nonzero(cloud)&&nonzero(tip))){
            b.avertissements().add("NUMERIQUE!B38 : trafic ambigu ou unité invalide ; non transféré.");return;
        }
        add(db,id,b,lock,out,"TRAFIC:trafic_cloud_utilisateur","NUMERIQUE!B38","Go",n(cloud));
        add(db,id,b,lock,out,"TRAFIC:trafic_tip_utilisateur","NUMERIQUE!B39","Go",n(tip));
        add(db,id,b,lock,out,"TRAFIC:use_method_simplifiee","NUMERIQUE — méthode semi détaillée","code",BigDecimal.ZERO);
    }
    private static void immobilisations(JdbcTemplate db,long id,LecteurBilan.Bilan b,boolean lock,List<ChampsHistoriques.Champ> out,Map<String,Object> v){
        boolean pv=present(v,6,"BCE")||present(v,7,"BCE")||present(v,8,"BCE");
        if(pv){
            boolean valide=eq(v.get("B5"),"Puissance totale (kW)")&&eq(v.get("C5"),"Durée de vie")&&eq(v.get("D5"),"Emissions GES connues ?")
                &&eq(v.get("E5"),"Emissions de GES réelles (TCO2e/an)");
            var valeurs=new LinkedHashMap<String,BigDecimal>();
            String[] p={"installation_complete","panneaux","onduleur"};
            for(int j=0;j<3;j++){
                int r=6+j;Object q=v.get("B"+r),d=v.get("C"+r),e=v.get("E"+r),flag=v.get("D"+r);
                boolean actif=present(v,r,"BCE"),oui=eq(flag,"Oui"),non=eq(flag,"Non");
                if(actif&&(!eq(v.get("A"+r),List.of("Installation complète","Panneaux","Onduleurs").get(j))||(!oui&&!non)
                    ||(oui&&(!num(e,false)||nonzero(q)||nonzero(d)))||(!oui&&(nonzero(e)||j==0||!num(q,false)||!num(d,true)||!nonzero(d)))))
                    valide=false;
                if(!actif){q=null;d=null;e=null;oui=false;}
                if((q!=null&&!num(q,false))||(d!=null&&!num(d,true))||(e!=null&&!num(e,false))){valide=false;continue;}
                valeurs.put(p[j]+"_emission_de_ges",n(e));valeurs.put(p[j]+"_is_emissiongesconnues",oui?BigDecimal.ONE:BigDecimal.ZERO);
                if(j>0){valeurs.put(p[j]+"_puissance_totale",n(q));valeurs.put(p[j]+"_duree_de_vie",n(d));}
            }
            if(present(v,6,"BCE")&&(present(v,7,"BCE")||present(v,8,"BCE")))valide=false;
            if(valide)valeurs.forEach((c,x)->add(db,id,b,lock,out,"PV:"+c,"AUTRES IMMOB — "+c,c.endsWith("de_ges")?"tCO₂e/an":c.endsWith("puissance_totale")?"kW":c.endsWith("duree_de_vie")?"ans":"code",x));
            else b.avertissements().add("AUTRES IMMOB!B6 : photovoltaïque incomplet, doublon installation/composants ou câblage non pris en charge.");
        }
        if(present(v,9,"BCEF")){
            Object e=v.get("E9"),q=v.get("B7"),f=v.get("H9"),annuel=v.get("F9");
            boolean connue=eq(v.get("D9"),"Oui")&&num(e,false)&&!present(v,9,"BC");
            boolean calculee=eq(v.get("D9"),"Non")&&eq(v.get("B5"),"Puissance totale (kW)")&&eq(v.get("H5"),"Facteur d'émissions (kgCO2e/kW)")&&eq(v.get("F5"),"Emissions GES (TCO2e/an)")&&num(q,false)&&num(f,false)&&num(annuel,false)&&!present(v,9,"BCE")
                &&((BigDecimal)q).multiply((BigDecimal)f).movePointLeft(3).subtract((BigDecimal)annuel).abs().compareTo(new BigDecimal("0.00001"))<=0;
            if(eq(v.get("A9"),"Câblage et structures")&&eq(v.get("E5"),"Emissions de GES réelles (TCO2e/an)")&&
                !present(v,6,"BCE")&&(connue||calculee)){
                add(db,id,b,lock,out,"PV_CABLAGE:valeur","AUTRES IMMOB!"+(connue?"E9":"F9")+" — émissions annuelles "+(connue?"déclarées":"calculées et vérifiées"),"tCO₂e/an",n(connue?e:annuel));
                add(db,id,b,lock,out,"PV_CABLAGE:connu","AUTRES IMMOB!F9 — contribution annuelle disponible","code",BigDecimal.ONE);
            }else b.avertissements().add("AUTRES IMMOB!F9 : câblage ambigu ou risque de double comptage ; conservé dans l’archive.");
        }
        for(int j=0;j<MACHINES.length;j++){
            int r=20+j;if(!present(v,r,"BCDF"))continue;
            Object q=v.get("B"+r),p=v.get("C"+r),d=v.get("D"+r),e=v.get("F"+r),flag=v.get("E"+r);
            boolean oui=eq(flag,"Oui"),non=eq(flag,"Non");
            if(!eq(v.get("B19"),"Nombre")||!eq(v.get("C19"),"Poids du produit")||!eq(v.get("D19"),"Durée d'amortissement")
                ||!eq(v.get("E19"),"Emissions de GES précises connues?")||!eq(v.get("F19"),"Emissions réelles par produit (kgCO2e)")
                ||!eq(v.get("A"+r),List.of("Groupes électrogènes","Moteur électrique","Autres machines en kg demachines","Autres machines en € d'achats").get(j))
                ||!num(q,true)||!num(d,true)||!nonzero(d)||(!oui&&!non)||(p!=null&&!num(p,false))
                ||(oui&&!num(e,false))||(!oui&&nonzero(e))||(!oui&&j!=3&&!nonzero(p))||j==3&&nonzero(p)){
                b.avertissements().add("AUTRES IMMOB!B"+r+" : machine, poids ou amortissement invalide.");continue;
            }
            String group="MACHINE_"+MACHINES[j]+":",source="AUTRES IMMOB!B"+r;
            add(db,id,b,lock,out,group+"nombre",source,j==3?"€":"nombre",n(q));
            add(db,id,b,lock,out,group+"poids_du_produit",source,"kg",n(p));
            add(db,id,b,lock,out,group+"duree_amortissement",source,"ans",n(d));
            add(db,id,b,lock,out,group+"is_emission_connue",source,"code",oui?BigDecimal.ONE:BigDecimal.ZERO);
            add(db,id,b,lock,out,group+"emission_reelle",source,"kgCO₂e/produit",n(e));
        }
    }
}

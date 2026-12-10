package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import tcucl.back_tcucl.entity.onglet.numerique.enums.EnumNumerique_Equipement;

/** Import des listes à identité propre, sans fusion implicite ni écrasement. */
final class ImportListesHistoriques {
    private enum Cible {
        AUTO("vehicule","vehicule_onglet","vehicule_onglet_id",
                "modele_ou_immatriculation,valeur_enum_type_vehicule,nombre_vehicules_identiques,nombre_kilometres_par_voiture_moyen"),
        NUMERIQUE("equipement_numerique","numerique_onglet","equipement_numerique_id",
                "valeur_enum_equipement,nombre,duree_amortissement,emissions_ges_precises_connues,emissions_reelles_par_produit_kgco2e");
        final String table,parent,lien,colonnes;
        Cible(String table,String parent,String lien,String colonnes){this.table=table;this.parent=parent;this.lien=lien;this.colonnes=colonnes;}
        long parent(JdbcTemplate db,long anneeId,boolean verrouiller) {
            var ids=db.queryForList("select id from "+parent+" where annee_id=?"+(verrouiller?" for update":""),Long.class,anneeId);
            if(ids.size()!=1) throw new IllegalStateException("Onglet "+parent+" absent ou ambigu.");
            return ids.get(0);
        }
    }
    record Proposition(String poste,String source,String description,List<Object> valeurs,boolean listeOccupee) {}
    record Modification(String poste,String source,long anneeId,long parentId,long id,String contenu) {}
    record EtatLigne(Modification modification,boolean conflit,String motif) {}
    static List<Proposition> comparer(JdbcTemplate db,long id, LecteurBilan.Bilan b,boolean lock) {
        var resultat=new ArrayList<Proposition>();
        for(var p:b.postes()) {
            if(!Set.of("AUTO","NUMERIQUE").contains(p.nom()))continue;
            var c=Cible.valueOf(p.nom());
            var v=new HashMap<String,Object>();p.cellules().forEach(x->v.put(x.adresse(),x.valeur()));
            List<Proposition> valides=c==Cible.AUTO?vehicules(v,b):equipements(v,b);
            if(valides.isEmpty())continue;
            boolean occupee=id!=0 && Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from "+c.table+" where "+c.lien+"=?)",
                    Boolean.class,c.parent(db,id,lock)));
            if(occupee)b.avertissements().add(c.name()+" : liste métier déjà renseignée, aucune ligne ajoutée automatiquement.");
            valides.forEach(x->resultat.add(new Proposition(x.poste,x.source,x.description,x.valeurs,occupee)));
        }
        return resultat;
    }
    private static List<Proposition> vehicules(Map<String,Object> v,LecteurBilan.Bilan b) {
        var out=new ArrayList<Proposition>();
        boolean format=egal(v.get("B6"),"Modèle / immatriculation")&&egal(v.get("C6"),"Type véhicule")
            &&egal(v.get("D6"),"Nombre de véhicules identiques")&&egal(v.get("E6"),"Nombre de kilomètres PAR VOITURE moyen (km/an)");
        for(int r=7;r<=21;r++) {
            Object nom=v.get("B"+r),type=v.get("C"+r),n=v.get("D"+r),km=v.get("E"+r);
            if(nom==null && type==null && n==null && km==null)continue;
            int code=egal(type,"Voiture thermique")?0:egal(type,"Voiture électrique")?1:egal(type,"Voiture hybride")?2:-1;
            if(!format||!(nom instanceof String s)||s.isBlank()||s.length()>255||code<0||!entier(n)||!positif(km)) {
                b.avertissements().add("AUTO!B"+r+" : véhicule incomplet ou unité non reconnue, ligne non importée.");continue;
            }
            out.add(new Proposition("AUTO","AUTO!B"+r,s+" · "+type+" · "+n+" véhicule(s) · "+km+" km/an chacun",
                    List.of(s,code,((BigDecimal)n).intValueExact(),((BigDecimal)km).floatValue()),false));
        }
        return out;
    }
    private static List<Proposition> equipements(Map<String,Object> v,LecteurBilan.Bilan b) {
        var out=new ArrayList<Proposition>();
        boolean format=egal(v.get("B8"),"Nombre")&&egal(v.get("C8"),"Durée d'amortissement")
            &&egal(v.get("D8"),"Emissions de GES précises connues?")&&egal(v.get("E8"),"Emissions réelles par produit (kgCO2e)");
        for(int r=9;r<=28;r++) {
            Object n=v.get("B"+r);if(n==null || n instanceof BigDecimal x&&x.signum()==0)continue;
            Object d=v.get("C"+r),flag=v.get("D"+r),em=v.get("E"+r),nom=v.get("A"+r);
            var type=Arrays.stream(EnumNumerique_Equipement.values()).filter(t->egal(nom,t.getLibelle())).findFirst();
            boolean oui=egal(flag,"Oui"),non=egal(flag,"Non");
            if(!format||type.isEmpty()||!entier(n)||!entier(d)||(!oui&&!non)
                    ||(oui&&(!positif(em)||((BigDecimal)em).signum()==0))
                    ||(non&&em!=null&&(!(em instanceof BigDecimal y)||y.signum()!=0))) {
                b.avertissements().add("NUMERIQUE!B"+r+" : équipement incomplet (quantité, durée ou émissions), ligne non importée.");continue;
            }
            out.add(new Proposition("NUMERIQUE","NUMERIQUE!B"+r,nom+" · "+n+" unité(s) · "+d+" ans",
                    List.of(type.get().getCode(),((BigDecimal)n).intValueExact(),((BigDecimal)d).intValueExact(),oui,
                        oui?((BigDecimal)em).floatValue():0f),false));
        }
        return out;
    }
    private static boolean egal(Object v,String s){return v instanceof String x&&LecteurBilan.cle(x).equals(LecteurBilan.cle(s));}
    private static boolean positif(Object v){return v instanceof BigDecimal n&&n.signum()>=0&&Float.isFinite(n.floatValue());}
    private static boolean entier(Object v){return positif(v)&&((BigDecimal)v).signum()>0&&((BigDecimal)v).stripTrailingZeros().scale()<=0&&((BigDecimal)v).compareTo(BigDecimal.valueOf(Integer.MAX_VALUE))<=0;}
    static List<Modification> appliquer(JdbcTemplate db,long anneeId,List<Proposition> propositions) {
        var journal=new ArrayList<Modification>();
        for(Cible c:Cible.values()) {
            var lignes=propositions.stream().filter(p->p.poste.equals(c.name())&&!p.listeOccupee).toList();
            if(lignes.isEmpty())continue;
            long parent=c.parent(db,anneeId,true);
            if(Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from "+c.table+" where "+c.lien+"=?)",Boolean.class,parent)))
                throw new IllegalStateException("La liste "+c.name()+" a changé.");
            for(var l:lignes) {
                var args=new ArrayList<>(l.valeurs);args.add(parent);
                String params=String.join(",",Collections.nCopies(args.size(),"?"));
                long id=db.queryForObject("insert into "+c.table+"("+c.colonnes+","+c.lien+") values("+params+") returning id",Long.class,args.toArray());
                String contenu=db.queryForObject("select to_jsonb(t)::text from "+c.table+" t where id=?",String.class,id);
                journal.add(new Modification(c.name(),l.source,anneeId,parent,id,contenu));
            }
        }
        return journal;
    }
    static List<EtatLigne> examiner(JdbcTemplate db,long entiteId,int annee,List<Modification> journal,boolean lock) {
        var resultat=new ArrayList<EtatLigne>();
        for(var m:journal) {
            Cible c=Cible.valueOf(m.poste);
            var parents=db.queryForList("select p.id from "+c.parent+" p join annee a on a.id=p.annee_id where a.entite_id=? and a.annee_valeur=? and a.id=? and p.id=?"+(lock?" for update of p":""),Long.class,entiteId,annee,m.anneeId,m.parentId);
            var contenu=parents.isEmpty()?List.<String>of():db.queryForList("select to_jsonb(t)::text from "+c.table+" t where id=? and "+c.lien+"=?"+(lock?" for update":""),String.class,m.id,m.parentId);
            boolean conflit=contenu.size()!=1||!contenu.get(0).equals(m.contenu);
            resultat.add(new EtatLigne(m,conflit,conflit?"Ligne supprimée, déplacée ou modifiée depuis l’import.":null));
        }
        return resultat;
    }
    static void restaurer(JdbcTemplate db,List<EtatLigne> etats) {
        if(etats.stream().anyMatch(EtatLigne::conflit))throw new IllegalStateException("Restauration en conflit.");
        for(var e:etats) {
            var m=e.modification; Cible c=Cible.valueOf(m.poste);
            if(db.update("delete from "+c.table+" where id=? and "+c.lien+"=?",m.id,m.parentId)!=1)
                throw new IllegalStateException("Ligne importée introuvable.");
        }
    }
}

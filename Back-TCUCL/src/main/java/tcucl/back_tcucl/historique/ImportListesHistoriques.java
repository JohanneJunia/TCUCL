package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import tcucl.back_tcucl.entity.onglet.numerique.enums.EnumNumerique_Equipement;

/** Import des listes à identité propre, sans fusion implicite ni écrasement. */
final class ImportListesHistoriques {
    enum Cible {
        AUTO("vehicule","vehicule_onglet","vehicule_onglet_id",
                "modele_ou_immatriculation,valeur_enum_type_vehicule,nombre_vehicules_identiques,nombre_kilometres_par_voiture_moyen"),
        NUMERIQUE("equipement_numerique","numerique_onglet","equipement_numerique_id",
                "valeur_enum_equipement,nombre,duree_amortissement,emissions_ges_precises_connues,emissions_reelles_par_produit_kgco2e"),
        VOYAGES("voyage_mob_internationale","mob_international_onglet","voyage_mob_internationale_id",
                "valeur_enum_mob_internationale_pays,pros_avion,pros_train,stages_etudiants_avion,stages_etudiants_train,semestres_etudiants_avion,semestres_etudiants_train,formation_continue_avion,formation_continue_train"),
        FUGITIVES("machine_emission_fugitive","emission_fugitive_onglet","emission_fugitive_onglet_id",
                "description_machine,valeur_enum_type_fluide,quantite_fluide_kg,taux_de_fuite_connu,taux_de_fuite,valeur_enum_type_machine"),
        PARKINGS("parking_voirie","parking_voirie_onglet","parking_voirie_onglet_id",
                "nom_ou_adresse,date_construction,emissions_ges_connues,emissions_ges_reelles,valeur_enum_type,nombrem2,valeur_enum_type_structure"),
        BATIMENTS("batiment_existant_ou_neuf_construit","batiment_onglet","batiment_onglet_id",
                "nom_ou_adresse,date_construction,date_derniere_grosse_renovation,acv_batiment_realisee,emissions_ges_reellestco2,valeur_enum_type_batiment,surface_enm2,valeur_enum_type_structure",
                "batiment_onglet_associe_batiment","batiment_id","nom_ou_adresse"),
        ENTRETIENS("entretien_courant","batiment_onglet","batiment_onglet_id",
                "nom_adresse,valeur_enum_type_travaux,date_travaux,valeur_enum_type_batiment,surface_concernee,duree_amortissement",
                "batiment_onglet_associe_entretien","entretien_id","nom_adresse"),
        MOBILIER("mobilier_electromenager","batiment_onglet","batiment_onglet_id",
                "valeur_enum_mobilier,quantite,poids_du_produit,duree_amortissement,date_ajout");
        final String table,parent,lien,colonnes,jointure,cleJointure,nom;
        Cible(String table,String parent,String lien,String colonnes){this(table,parent,lien,colonnes,null,null,null);}
        Cible(String table,String parent,String lien,String colonnes,String jointure,String cleJointure,String nom){
            this.table=table;this.parent=parent;this.lien=lien;this.colonnes=colonnes;
            this.jointure=jointure;this.cleJointure=cleJointure;this.nom=nom;
        }
        boolean occupee(JdbcTemplate db,long parentId) {
            return Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from "+(jointure==null?table:jointure)+" where "+lien+"=?)",Boolean.class,parentId));
        }
        boolean existeAutreAnnee(JdbcTemplate db,long entiteId,Object nomSource) {
            if(jointure==null)return false;
            return Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from "+table+" t join "+jointure+" j on j."+cleJointure+"=t.id join "+parent+" p on p.id=j."+lien+" join annee a on a.id=p.annee_id where a.entite_id=? and lower(trim(t."+nom+"))=lower(trim(?)))",Boolean.class,entiteId,nomSource));
        }
        long parent(JdbcTemplate db,long anneeId,boolean verrouiller) {
            var ids=db.queryForList("select id from "+parent+" where annee_id=?"+(verrouiller?" for update":""),Long.class,anneeId);
            if(ids.size()!=1) throw new IllegalStateException("Onglet "+parent+" absent ou ambigu.");
            return ids.get(0);
        }
    }
    record Proposition(String poste,String source,String description,List<Object> valeurs,boolean listeOccupee) {}
    record Modification(String poste,String source,long anneeId,long parentId,long id,String contenu) {}
    record EtatLigne(Modification modification,boolean conflit,String motif) {}
    static List<Proposition> comparer(JdbcTemplate db,long id,long entiteId, LecteurBilan.Bilan b,boolean lock) {
        var resultat=new ArrayList<Proposition>();
        var propositions=new ArrayList<Proposition>();
        for(var p:b.postes()) {
            var v=new HashMap<String,Object>();p.cellules().forEach(x->v.put(x.adresse(),x.valeur()));
            switch(p.nom()) {
                case "AUTO" -> propositions.addAll(vehicules(v,b));
                case "NUMERIQUE" -> propositions.addAll(equipements(v,b));
                default -> propositions.addAll(ImportPatrimoine.lire(p,v,b));
            }
        }
        for(Cible c:Cible.values()) {
            var lignes=propositions.stream().filter(x->x.poste.equals(c.name())).toList();
            if(lignes.isEmpty())continue;
            long parent=id==0?0:c.parent(db,id,lock);
            boolean occupee=id!=0&&c.occupee(db,parent);
            if(occupee)b.avertissements().add(c.name()+" : liste métier déjà renseignée, aucune ligne ajoutée automatiquement.");
            for(var x:lignes) {
                boolean doublon=c.jointure!=null && (c.existeAutreAnnee(db,entiteId,x.valeurs.get(0))
                        || lignes.stream().filter(y->LecteurBilan.cle(y.valeurs.get(0).toString()).equals(LecteurBilan.cle(x.valeurs.get(0).toString()))).count()>1);
                if(doublon)b.avertissements().add(x.source+" : patrimoine déjà associé à une autre année ; rapprochement manuel nécessaire.");
                resultat.add(new Proposition(x.poste,x.source,x.description,x.valeurs,occupee||doublon));
            }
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
            if(c.occupee(db,parent)) throw new IllegalStateException("La liste "+c.name()+" a changé.");
            for(var l:lignes) {
                if(c.jointure!=null&&c.existeAutreAnnee(db,db.queryForObject("select entite_id from annee where id=?",Long.class,anneeId),l.valeurs.get(0))) throw new IllegalStateException("Patrimoine déjà présent.");
                var args=new ArrayList<>(l.valeurs);
                // Les dates ISO du contrat d'aperçu sont converties uniquement pour les colonnes date.
                String[] cols=c.colonnes.split(",");
                for(int i=0;i<cols.length;i++) if(cols[i].startsWith("date_")&&args.get(i)!=null)
                    args.set(i,java.sql.Date.valueOf(args.get(i).toString()));
                if(c.jointure==null)args.add(parent);
                String params=String.join(",",Collections.nCopies(args.size(),"?"));
                String sql="insert into "+c.table+"("+c.colonnes+(c.jointure==null?","+c.lien:"")+") values("+params+") returning id";
                // La séquence Hibernate utilise des blocs de 50 ; nextval réserve un nouveau bloc, dont seul le dernier id est utilisé ici.
                if(c==Cible.PARKINGS)sql="insert into "+c.table+"(id,"+c.colonnes+","+c.lien+") values(nextval('parking_voirie_seq'),"+params+") returning id";
                long id=db.queryForObject(sql,Long.class,args.toArray());
                if(c.jointure!=null)db.update("insert into "+c.jointure+"("+c.lien+","+c.cleJointure+") values(?,?)",parent,id);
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
            List<String> contenu=List.of();
            if(!parents.isEmpty()) {
                if(c.jointure==null)contenu=db.queryForList("select to_jsonb(t)::text from "+c.table+" t where id=? and "+c.lien+"=?"+(lock?" for update":""),String.class,m.id,m.parentId);
                else {
                    var row=db.queryForList("select to_jsonb(t)::text from "+c.table+" t where id=?"+(lock?" for update":""),String.class,m.id);
                    var liens=db.queryForList("select "+c.lien+" from "+c.jointure+" where "+c.cleJointure+"=?"+(lock?" for update":""),Long.class,m.id);
                    if(liens.size()==1&&liens.get(0)==m.parentId)contenu=row;
                }
            }
            boolean conflit=contenu.size()!=1||!contenu.get(0).equals(m.contenu);
            resultat.add(new EtatLigne(m,conflit,conflit?"Ligne supprimée, déplacée ou modifiée depuis l’import.":null));
        }
        return resultat;
    }
    static void restaurer(JdbcTemplate db,List<EtatLigne> etats) {
        if(etats.stream().anyMatch(EtatLigne::conflit))throw new IllegalStateException("Restauration en conflit.");
        for(var e:etats) {
            var m=e.modification; Cible c=Cible.valueOf(m.poste);
            if(c.jointure!=null && db.update("delete from "+c.jointure+" where "+c.cleJointure+"=? and "+c.lien+"=?",m.id,m.parentId)!=1)
                throw new IllegalStateException("Association importée introuvable.");
            int supprime=c.jointure==null?db.update("delete from "+c.table+" where id=? and "+c.lien+"=?",m.id,m.parentId):
                db.update("delete from "+c.table+" where id=? and not exists(select 1 from "+c.jointure+" where "+c.cleJointure+"=?)",m.id,m.id);
            if(supprime!=1)
                throw new IllegalStateException("Ligne importée introuvable.");
        }
    }
}

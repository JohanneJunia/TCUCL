package tcucl.back_tcucl.historique;
import java.util.*;
import java.math.BigDecimal;
import org.springframework.jdbc.core.JdbcTemplate;
import tcucl.back_tcucl.entity.onglet.mobInternationale.enums.EnumMobInternationale_Pays;

final class ComplementVoyages {
    private static final List<String> COLS=List.of("pros_avion","pros_train","stages_etudiants_avion","stages_etudiants_train",
        "semestres_etudiants_avion","semestres_etudiants_train","formation_continue_avion","formation_continue_train");
    private static final List<String> CLES=List.of("PA","PT","SA","ST","EA","ET","A","T");
    private static final List<String> LIBELLES=List.of("professionnels avion","professionnels train","stages avion","stages train","semestres avion","semestres train","formation continue avion","formation continue train");
    static JournalImportHistorique.Cible cible(String cle){
        if(!cle.matches("VOYAGE_FORMATION:[0-9]{1,4}:(PA|PT|SA|ST|EA|ET|A|T)"))return null;
        var parts=cle.split(":");int code=Integer.parseInt(parts[1]);
        if(Arrays.stream(EnumMobInternationale_Pays.values()).noneMatch(p->p.getCode()==code))return null;
        return new JournalImportHistorique.Cible("voyage_mob_internationale",COLS.get(CLES.indexOf(parts[2])),
            "voyage_mob_internationale_id in (select id from mob_international_onglet where annee_id=?) and valeur_enum_mob_internationale_pays="+code);
    }
    static void comparer(JdbcTemplate db,long id,LecteurBilan.Bilan b,boolean lock,List<ChampsHistoriques.Champ> out){
        for(var p:b.postes())if(p.nom().equals("MOB INTERNATIO")){
            var v=new HashMap<String,Object>();p.cellules().forEach(c->v.put(c.adresse(),c.valeur()));
            var d=FormatHistorique.decalage(v,FormatHistorique.MOBILITE);
            if(d.isEmpty())continue;
            boolean formation=FormatHistorique.texte(v.get("I"+(6+d.getAsInt())),"Formation continue / exec")&&
                FormatHistorique.texte(v.get("I"+(7+d.getAsInt())),"Avion")&&FormatHistorique.texte(v.get("J"+(7+d.getAsInt())),"Train");
            var copies=new ArrayList<ImportListesHistoriques.Proposition>();
            var temporaire=new LecteurBilan.Bilan(b.annee(),b.salaries(),b.etudiants(),b.nomSource(),b.secteurs(),b.total(),b.postes(),b.facteurs(),new ArrayList<>(),new ArrayList<>());
            ImportPatrimoine.voyages(v,temporaire,copies);
            for(var l:copies){
                int code=(Integer)l.valeurs().get(0);String prefix="VOYAGE_FORMATION:"+code+":";
                var c=cible(prefix+"A");
                var rows=db.query("select "+String.join(",",COLS)+" from "+c.table()+" where "+c.filtre()+(lock?" for update":""),
                    (rs,i)->{var a=new ArrayList<BigDecimal>();for(int j=1;j<=8;j++)a.add(rs.getBigDecimal(j));return a;},id);
                if(rows.size()!=1)continue;
                var a=rows.get(0);
                int n=formation?8:6;
                var proposes=new ArrayList<BigDecimal>();
                boolean autres=false, changement=false;
                for(int j=0;j<n;j++){
                    var x=BigDecimal.valueOf(((Number)l.valeurs().get(j+1)).intValue());
                    proposes.add(x);
                    boolean diff=(a.get(j)==null?BigDecimal.ZERO:a.get(j)).compareTo(x)!=0;
                    changement|=diff;autres|=diff&&j<6;
                }
                if(!changement)continue;
                // Si la formation continue seule est différente, garder les clés historiques V13.
                // Sinon présenter l'ensemble des catégories documentées dans un groupe indivisible.
                for(int j=autres?0:6;j<n;j++)
                    out.add(new ChampsHistoriques.Champ(prefix+CLES.get(j),l.source()+" — "+l.description()+" — "+LIBELLES.get(j),"trajets",a.get(j),proposes.get(j)));
            }
        }
    }
}

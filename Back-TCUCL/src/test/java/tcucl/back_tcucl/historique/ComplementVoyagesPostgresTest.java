package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.sql.DriverManager;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import tcucl.back_tcucl.entity.onglet.mobInternationale.enums.EnumMobInternationale_Pays;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="TCUCL_TEST_JDBC_URL",matches=".+")
class ComplementVoyagesPostgresTest {
    @Test void complementGroupeEtRestaurationSansEcraserAutresTrajets() throws Exception {
        try(var c=DriverManager.getConnection(System.getenv("TCUCL_TEST_JDBC_URL"),
            System.getenv("TCUCL_TEST_DB_USER"),System.getenv("TCUCL_TEST_DB_PASSWORD"))){
            c.setAutoCommit(false);
            try{
                var db=new JdbcTemplate(new SingleConnectionDataSource(c,true));
                db.execute("create temp table annee(id bigint, entite_id bigint, annee_valeur integer)");
                db.execute("create temp table mob_international_onglet(id bigint, annee_id bigint)");
                db.execute("create temp table voyage_mob_internationale(id bigint, voyage_mob_internationale_id bigint, valeur_enum_mob_internationale_pays integer, pros_avion integer, pros_train integer, stages_etudiants_avion integer, stages_etudiants_train integer, semestres_etudiants_avion integer, semestres_etudiants_train integer, formation_continue_avion integer, formation_continue_train integer)");
                db.update("insert into annee values(1,2,2024)");
                db.update("insert into mob_international_onglet values(3,1)");
                db.update("insert into voyage_mob_internationale values(4,3,?,5,0,0,0,0,0,2,0)",EnumMobInternationale_Pays.ITALIE.getCode());
                var v=new HashMap<String,Object>(FormatHistorique.MOBILITE);
                v.put("I6","Formation continue / exec");v.put("I7","Avion");v.put("J7","Train");
                v.put("B9","Italie");v.put("C9",BigDecimal.valueOf(5));v.put("I9",BigDecimal.TEN);v.put("J9",BigDecimal.ONE);
                var cellules=v.entrySet().stream().map(e->new LecteurBilan.Cellule(e.getKey(),e.getValue(),false)).toList();
                var b=new LecteurBilan.Bilan(2024,0,0,"test",Map.of(),BigDecimal.ZERO,List.of(new LecteurBilan.Poste("MOB INTERNATIO",cellules)),List.of(),new ArrayList<>(),new ArrayList<>());
                var champs=new ArrayList<ChampsHistoriques.Champ>();
                ComplementVoyages.comparer(db,1,b,true,champs);
                assertEquals(2,champs.size());
                assertEquals(ChampsHistoriques.groupe(champs.get(0).cle()),ChampsHistoriques.groupe(champs.get(1).cle()));
                assertTrue(ChampsHistoriques.appliquer(db,1,champs,Set.of()).isEmpty());
                var journal=ChampsHistoriques.appliquer(db,1,champs,Set.of(champs.get(0).cle(),champs.get(1).cle()));
                assertEquals(2,journal.size());
                assertEquals(10,db.queryForObject("select formation_continue_avion from voyage_mob_internationale",Integer.class));
                assertEquals(5,db.queryForObject("select pros_avion from voyage_mob_internationale",Integer.class));
                var etats=JournalImportHistorique.examiner(db,2,2024,journal,true);
                assertFalse(etats.stream().anyMatch(JournalImportHistorique.EtatChamp::conflit));
                JournalImportHistorique.restaurer(db,etats);
                assertEquals(2,db.queryForObject("select formation_continue_avion from voyage_mob_internationale",Integer.class));
                db.update("update voyage_mob_internationale set pros_avion=9");
                champs.clear();ComplementVoyages.comparer(db,1,b,true,champs);
                assertEquals(8,champs.size());
                assertTrue(ChampsHistoriques.appliquer(db,1,champs,Set.of()).isEmpty());
                assertEquals(9,db.queryForObject("select pros_avion from voyage_mob_internationale",Integer.class));
                var complet=ChampsHistoriques.appliquer(db,1,champs,champs.stream().map(ChampsHistoriques.Champ::cle).collect(java.util.stream.Collectors.toSet()));
                assertEquals(5,db.queryForObject("select pros_avion from voyage_mob_internationale",Integer.class));
                JournalImportHistorique.restaurer(db,JournalImportHistorique.examiner(db,2,2024,complet,true));
                assertEquals(9,db.queryForObject("select pros_avion from voyage_mob_internationale",Integer.class));
            }finally{c.rollback();}
        }
    }
}

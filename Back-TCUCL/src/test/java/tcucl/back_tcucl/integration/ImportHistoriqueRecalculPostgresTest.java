package tcucl.back_tcucl.integration;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;
import tcucl.back_tcucl.service.SyntheseEGESService;
import org.springframework.beans.factory.annotation.Autowired;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ImportHistoriqueRecalculPostgresTest extends SupportParcoursPostgres {
    @Autowired SyntheseEGESService syntheses;

    @Test
    @Transactional
    void initialiserUneAnneeEtChoisirLaSourceSansPerdreLeClasseur() throws Exception {
        String chemin=System.getenv("TCUCL_TEST_BILAN_XLSX");
        byte[] bytes;
        if(chemin!=null&&!chemin.isBlank()) bytes=Files.readAllBytes(Path.of(chemin));
        else try(var in=getClass().getResourceAsStream("/bilans/junia-2025.xlsx")) {
            assertNotNull(in,"Classeur JUNIA absent");bytes=in.readAllBytes();
        }
        var entite=entites.saveAndFlush(nouvelleEntite(2093));
        long id=entite.getId();
        String token=creerCompte(entite,true);
        String url="/api/historiques/"+id;
        var fichier=new MockMultipartFile("file","junia.xlsx","application/octet-stream",bytes);
        var apercu=mvc.perform(multipart(url+"/apercu").file(fichier).header(AUTHORIZATION,token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.anneeACreer").value(true))
                .andReturn().getResponse().getContentAsString();
        String empreinte=json.readTree(apercu).get("empreinte").asText();
        assertEquals(0,jdbc.queryForObject("select count(*) from annee where entite_id=? and annee_valeur=2025",Integer.class,id));
        mvc.perform(multipart(url+"/confirmer").file(fichier).param("empreinte",empreinte).header(AUTHORIZATION,token))
                .andExpect(status().isCreated());
        relireDepuisPostgres();
        long anneeId=annee(id,2025).getId();
        assertEquals(4112,jdbc.queryForObject("select nb_etudiant from general_onglet where annee_id=?",Integer.class,anneeId));
        assertEquals(4.239,jdbc.queryForObject("select d.quantite_tonne from dechet d join dechet_onglet o on o.ordures_menageres_id=d.id where o.annee_id=?",Double.class,anneeId),0.00001);
        assertEquals(3384.484,syntheses.getSyntheseEGESResultat(id,2025).getBilanCarboneTotalGlobal(),0.001);
        String revision=jdbc.queryForObject("select revision::text from bilan_historique where entite_id=? and annee=2025",String.class,id);
        mvc.perform(get(url+"/2025/recalcul").header(AUTHORIZATION,token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.source").value("ARCHIVE"));
        mvc.perform(put(url+"/2025/source-synthese").param("source","RECALCUL").param("revision",revision).header(AUTHORIZATION,token))
                .andExpect(status().isNoContent());
        assertEquals(4511,syntheses.getSyntheseEGESResultat(id,2025).getEffectifTotal());
        jdbc.update("update general_onglet set nb_etudiant=4200 where annee_id=?",anneeId);
        relireDepuisPostgres();
        assertEquals(4599,syntheses.getSyntheseEGESResultat(id,2025).getEffectifTotal());
        mvc.perform(get(url+"/2025/source").header(AUTHORIZATION,token)).andExpect(content().bytes(bytes));
        mvc.perform(put(url+"/2025/source-synthese").param("source","ARCHIVE").param("revision",revision).header(AUTHORIZATION,token))
                .andExpect(status().isConflict());
        String nouvelleRevision=jdbc.queryForObject("select revision::text from bilan_historique where entite_id=? and annee=2025",String.class,id);
        mvc.perform(put(url+"/2025/source-synthese").param("source","ARCHIVE").param("revision",nouvelleRevision).header(AUTHORIZATION,token))
                .andExpect(status().isNoContent());
        assertEquals(4511,syntheses.getSyntheseEGESResultat(id,2025).getEffectifTotal());
    }
}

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
            org.junit.jupiter.api.Assumptions.assumeTrue(in!=null,"Classeur JUNIA 2025 absent (src/test/resources/bilans/junia-2025.xlsx ou TCUCL_TEST_BILAN_XLSX) : test ignoré.");bytes=in.readAllBytes();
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
                .andExpect(status().isConflict());
        assertEquals(4511,syntheses.getSyntheseEGESResultat(id,2025).getEffectifTotal());
        // Simuler un ancien import ne couvrant pas le réseau de chaleur.
        jdbc.update("update energie_onglet set conso_reseau_ville=0 where annee_id=?",anneeId);
        jdbc.update("""
          update bilan_historique set journal_import=(select coalesce(jsonb_agg(e),'[]'::jsonb)
          from jsonb_array_elements(journal_import) e where e->>'cle' not like 'ENERGIE:reseau_ville:%')
          where entite_id=? and annee=2025
          """,id);
        relireDepuisPostgres();
        var complement=json.readTree(mvc.perform(post(url+"/2025/complement/apercu").header(AUTHORIZATION,token)
            .contentType("application/json").content("{}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertTrue(complement.path("groupes").toString().contains("ENERGIE:reseau_ville"));
        var demande=json.createObjectNode();
        demande.put("revision",complement.path("revision").asText());demande.put("empreinte",complement.path("empreinte").asText());
        demande.putArray("groupes").add("ENERGIE:reseau_ville");demande.putArray("listes");
        demande.putObject("noms");demande.put("motif","D10 vérifiée");demande.put("confirmer",true);
        mvc.perform(post(url+"/2025/complement/confirmer").header(AUTHORIZATION,token).contentType("application/json")
            .content(json.writeValueAsString(demande))).andExpect(status().isOk());
        assertEquals(2802f,jdbc.queryForObject("select conso_reseau_ville from energie_onglet where annee_id=?",Float.class,anneeId));
        assertEquals(1,jdbc.queryForObject("select jsonb_array_length(journal_complements) from bilan_historique where entite_id=? and annee=2025",Integer.class,id));
        mvc.perform(post(url+"/2025/complement/confirmer").header(AUTHORIZATION,token).contentType("application/json")
            .content(json.writeValueAsString(demande))).andExpect(status().isConflict());
        relireDepuisPostgres();
        var c=json.readTree(mvc.perform(get(url+"/2025/recalcul").header(AUTHORIZATION,token))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        var mixte=json.createObjectNode();mixte.put("revision",c.path("revision").asText());
        mixte.put("empreinte",c.path("empreinteSecteurs").asText());mixte.put("motif","Conservation du détail historique");
        mixte.put("confirmer",true);mixte.putArray("secteurs").add("INTERNATIONAL");
        mvc.perform(post(url+"/2025/reconciliation-bilan").header(AUTHORIZATION,token).contentType("application/json")
            .content(json.writeValueAsString(mixte))).andExpect(status().isUnprocessableEntity());
        mixte.putArray("secteurs").add("FUGITIVES");
        mvc.perform(post(url+"/2025/reconciliation-bilan").header(AUTHORIZATION,token).contentType("application/json")
            .content(json.writeValueAsString(mixte))).andExpect(status().isOk()).andExpect(jsonPath("$.source").value("RECONCILIE"));
        assertEquals(715f,syntheses.getSyntheseEGESResultat(id,2025).getMobiliteInternationalGlobal());
        var resultatMixte=syntheses.getSyntheseEGESResultat(id,2025);
        assertNull(resultatMixte.getBilanCarboneTotalScope());
        assertTrue(resultatMixte.isBilanReconcilie());
        assertTrue(resultatMixte.isCalculComplet());
        assertNotNull(resultatMixte.getReferenceHistorique());
        assertEquals(9772f,resultatMixte.getSurfaceTotaleBatiments());
        assertEquals(503.991f,resultatMixte.getConsoEnergieFinaleParM2(),0.001);
        assertNotNull(resultatMixte.getReferenceHistorique().getBilanCarboneTotalScope());
        jdbc.update("update general_onglet set nb_etudiant=4200 where annee_id=?",anneeId);
        relireDepuisPostgres();
        assertEquals(4511,syntheses.getSyntheseEGESResultat(id,2025).getEffectifTotal());
        mvc.perform(get(url+"/2025/source").header(AUTHORIZATION,token)).andExpect(content().bytes(bytes));
        mvc.perform(put(url+"/2025/source-synthese").param("source","ARCHIVE").param("revision","perimee").header(AUTHORIZATION,token))
                .andExpect(status().isConflict());
        String nouvelleRevision=jdbc.queryForObject("select revision::text from bilan_historique where entite_id=? and annee=2025",String.class,id);
        mvc.perform(put(url+"/2025/source-synthese").param("source","ARCHIVE").param("revision",nouvelleRevision).header(AUTHORIZATION,token))
                .andExpect(status().isNoContent());
        assertEquals(4511,syntheses.getSyntheseEGESResultat(id,2025).getEffectifTotal());
    }
    @Test
    @Transactional
    void completerLesListesPartiellesSansEcraserEtSignalerLaRenovationFuture() throws Exception {
        String chemin=System.getenv("TCUCL_TEST_BILAN_XLSX");
        byte[] bytes;
        if(chemin!=null&&!chemin.isBlank())bytes=Files.readAllBytes(Path.of(chemin));
        else try(var in=getClass().getResourceAsStream("/bilans/junia-2025.xlsx")){
            org.junit.jupiter.api.Assumptions.assumeTrue(in!=null,"Classeur JUNIA 2025 absent (src/test/resources/bilans/junia-2025.xlsx ou TCUCL_TEST_BILAN_XLSX) : test ignoré.");bytes=in.readAllBytes();
        }
        var entite=entites.saveAndFlush(nouvelleEntite(2093));long id=entite.getId();
        String token=creerCompte(entite,true),url="/api/historiques/"+id;
        var fichier=new MockMultipartFile("file","junia.xlsx","application/octet-stream",bytes);
        var a=json.readTree(mvc.perform(multipart(url+"/apercu").file(fichier).header(AUTHORIZATION,token))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        mvc.perform(multipart(url+"/confirmer").file(fichier).param("empreinte",a.path("empreinte").asText()).header(AUTHORIZATION,token))
            .andExpect(status().isCreated());
        relireDepuisPostgres();
        long an=annee(id,2025).getId();
        long num=jdbc.queryForObject("select id from numerique_onglet where annee_id=?",Long.class,an);
        long bat=jdbc.queryForObject("select id from batiment_onglet where annee_id=?",Long.class,an);
        assertEquals(8,jdbc.queryForObject("select count(*) from equipement_numerique where equipement_numerique_id=?",Integer.class,num));
        // Reconstitue l'import ancien à 6 lignes sans les entretiens sans nom, et un entretien métier existant en conflit.
        jdbc.update("delete from equipement_numerique where equipement_numerique_id=? and valeur_enum_equipement in (11,19)",num);
        assertEquals(2,jdbc.queryForObject("select count(*) from batiment_onglet_associe_entretien where batiment_onglet_id=?",Integer.class,bat));
        var entretiensAuto=jdbc.queryForList("select entretien_id from batiment_onglet_associe_entretien where batiment_onglet_id=?",Long.class,bat);
        jdbc.update("delete from batiment_onglet_associe_entretien where batiment_onglet_id=?",bat);
        for(long e:entretiensAuto)jdbc.update("delete from entretien_courant where id=?",e);
        jdbc.update("""
            update bilan_historique set journal_lignes=(select coalesce(jsonb_agg(e),'[]'::jsonb)
            from jsonb_array_elements(journal_lignes) e where e->>'source' not in ('NUMERIQUE!B20','NUMERIQUE!B28','BATIMENTS!A25','BATIMENTS!A26'))
            where entite_id=? and annee=2025
            """,id);
        int travaux=tcucl.back_tcucl.entity.onglet.batiment.enums.EnumBatiment_TypeTravaux.CHAUFFAGE_VENTILATION_CLIMATISATION.getCode();
        long ancien=jdbc.queryForObject("""
            insert into entretien_courant(nom_adresse,valeur_enum_type_travaux,date_travaux,valeur_enum_type_batiment,surface_concernee,duree_amortissement)
            values('ALG',?,date '2024-09-01',4,9343,5) returning id
            """,Long.class,travaux);
        jdbc.update("insert into batiment_onglet_associe_entretien(batiment_onglet_id,entretien_id) values(?,?)",bat,ancien);
        relireDepuisPostgres();
        var noms=json.createObjectNode().put("BATIMENTS!A25","ALG").put("BATIMENTS!A26","IC2");
        var c=json.readTree(mvc.perform(post(url+"/2025/complement/apercu").header(AUTHORIZATION,token)
            .contentType("application/json").content(json.writeValueAsString(noms))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        var statuts=new java.util.HashMap<String,String>();
        c.path("lignes").forEach(l->statuts.put(l.path("source").asText(),l.path("statut").asText()));
        assertEquals("AJOUTER",statuts.get("NUMERIQUE!B20"));assertEquals("AJOUTER",statuts.get("NUMERIQUE!B28"));
        assertEquals("DEJA_PRESENT",statuts.get("NUMERIQUE!B9"));
        assertEquals("CONFLIT",statuts.get("BATIMENTS!A25"));assertEquals("AJOUTER",statuts.get("BATIMENTS!A26"));
        assertTrue(c.path("avertissements").toString().contains("BATIMENTS!C17"));
        var d=json.createObjectNode().put("revision",c.path("revision").asText()).put("empreinte",c.path("empreinte").asText()).put("motif","Identités et facteurs vérifiés").put("confirmer",true);
        d.putArray("groupes");d.putArray("listes").add("NUMERIQUE").add("ENTRETIENS");d.set("noms",noms);
        mvc.perform(post(url+"/2025/complement/confirmer").header(AUTHORIZATION,token).contentType("application/json").content(json.writeValueAsString(d)))
            .andExpect(status().isOk());
        assertEquals(8,jdbc.queryForObject("select count(*) from equipement_numerique where equipement_numerique_id=?",Integer.class,num));
        assertEquals(7500,jdbc.queryForObject("select nombre from equipement_numerique where equipement_numerique_id=? and valeur_enum_equipement=19",Integer.class,num));
        assertFalse(jdbc.queryForObject("select emissions_ges_precises_connues from equipement_numerique where equipement_numerique_id=? and valeur_enum_equipement=11",Boolean.class,num));
        assertEquals(4,jdbc.queryForObject("select valeur_enum_type_batiment from entretien_courant where id=?",Integer.class,ancien));
        assertEquals(2,jdbc.queryForObject("select count(*) from batiment_onglet_associe_entretien where batiment_onglet_id=?",Integer.class,bat));
        mvc.perform(post(url+"/2025/complement/confirmer").header(AUTHORIZATION,token).contentType("application/json").content(json.writeValueAsString(d)))
            .andExpect(status().isConflict());
        var nouveau=json.readTree(mvc.perform(get(url+"/2025/recalcul").header(AUTHORIZATION,token)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertTrue(nouveau.path("rapport").path("anomaliesExcel").toString().contains("BATIMENTS!C17"));
        mvc.perform(get(url+"/2025/source").header(AUTHORIZATION,token)).andExpect(content().bytes(bytes));
    }
}

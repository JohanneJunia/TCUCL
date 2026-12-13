package tcucl.back_tcucl.integration;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ImportHistoriqueComplexePostgresTest extends SupportParcoursPostgres {
    private static void remplir(Workbook w,String feuille,int ligne,Object... cellules) {
        Row row=w.getSheet(feuille).getRow(ligne-1);
        if(row==null)row=w.getSheet(feuille).createRow(ligne-1);
        for(int i=0;i<cellules.length;i+=2){
            int colonne=((String)cellules[i]).charAt(0)-'A';
            Cell c=row.getCell(colonne,Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
            c.setBlank();Object v=cellules[i+1];
            if(v instanceof Number n)c.setCellValue(n.doubleValue());
            else if(v!=null)c.setCellValue(v.toString());
        }
    }
    private byte[] classeurComplete() throws Exception {
        String chemin=System.getenv("TCUCL_TEST_BILAN_XLSX");
        byte[] bytes;
        if(chemin!=null&&!chemin.isBlank())bytes=Files.readAllBytes(Path.of(chemin));
        else try(var in=getClass().getResourceAsStream("/bilans/junia-2025.xlsx")){
            org.junit.jupiter.api.Assumptions.assumeTrue(in!=null,"Classeur JUNIA 2025 absent (src/test/resources/bilans/junia-2025.xlsx ou TCUCL_TEST_BILAN_XLSX) : test ignoré.");bytes=in.readAllBytes();
        }
        try(var w=new XSSFWorkbook(new java.io.ByteArrayInputStream(bytes));var out=new ByteArrayOutputStream()){
            remplir(w,"MOB INTERNATIO",10,"C",3,"D",2);
            remplir(w,"EMISSIONS FUGITIVES",7,"B","Clim test","C","R134a","E",8,"F","Oui","G",0.075);
            Cell taux=w.getSheet("EMISSIONS FUGITIVES").getRow(6).getCell(6);
            var style=w.createCellStyle();style.setDataFormat(w.createDataFormat().getFormat("0%"));taux.setCellStyle(style);
            remplir(w,"PARKINGS",7,"B","Parking test","C",2010,"D","Non","F","Parking","G",200,"H","Béton armé");
            remplir(w,"BATIMENTS",25,"A","Atelier test");
            remplir(w,"ACHATS",45,"B",42);
            remplir(w,"NUMERIQUE",38,"B",1500);
            remplir(w,"AUTRES IMMOB",7,"B",20,"C",25,"D","Non");
            remplir(w,"AUTRES IMMOB",20,"B",2,"C",100,"D",10,"E","Oui","F",55);
            w.write(out);return out.toByteArray();
        }
    }

    @Test
    @Transactional
    void importerLesPostesCompletsEtAnnulerSansModifierLePatrimoineExistant() throws Exception {
        var entite=entites.saveAndFlush(nouvelleEntite(2093));long id=entite.getId();
        String token=creerCompte(entite,true),url="/api/historiques/"+id;
        var file=new MockMultipartFile("file","complet.xlsx","application/octet-stream",classeurComplete());
        var apercu=mvc.perform(multipart(url+"/apercu").file(file).header(AUTHORIZATION,token))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var a=json.readTree(apercu);
        mvc.perform(multipart(url+"/confirmer").file(file).param("empreinte",a.get("empreinte").asText()).header(AUTHORIZATION,token))
            .andExpect(status().isCreated());
        relireDepuisPostgres();
        long an=annee(id,2025).getId();
        assertEquals(3,jdbc.queryForObject("select pros_avion from voyage_mob_internationale v join mob_international_onglet o on o.id=v.voyage_mob_internationale_id where o.annee_id=?",Integer.class,an));
        assertEquals(7.5,jdbc.queryForObject("select taux_de_fuite from machine_emission_fugitive m join emission_fugitive_onglet o on o.id=m.emission_fugitive_onglet_id where o.annee_id=?",Double.class,an),0.0001);
        assertEquals(200,jdbc.queryForObject("select nombrem2 from parking_voirie p join parking_voirie_onglet o on o.id=p.parking_voirie_onglet_id where o.annee_id=?",Integer.class,an));
        assertEquals(9343,jdbc.queryForObject("select surface_concernee from entretien_courant e join batiment_onglet_associe_entretien j on j.entretien_id=e.id join batiment_onglet o on o.id=j.batiment_onglet_id where o.annee_id=? and e.nom_adresse='Atelier test'",Integer.class,an));
        // La seconde ligne, sans nom dans le classeur, est reprise sous une identité dérivée de sa ligne.
        assertEquals(1,jdbc.queryForObject("select count(*) from entretien_courant e join batiment_onglet_associe_entretien j on j.entretien_id=e.id join batiment_onglet o on o.id=j.batiment_onglet_id where o.annee_id=? and e.nom_adresse like 'Entretien sans nom · %(BATIMENTS!A26)'",Integer.class,an));
        assertEquals(42,jdbc.queryForObject("select nombre_repas_servis_dominante_animale_boeuf from achat_restauration r join achat_onglet o on o.achat_restauration_id=r.id where o.annee_id=?",Integer.class,an));
        assertEquals(1,jdbc.queryForObject("select enum_valeur_methode from achat_restauration r join achat_onglet o on o.achat_restauration_id=r.id where o.annee_id=?",Integer.class,an));
        assertEquals(1500,jdbc.queryForObject("select trafic_cloud_utilisateur from numerique_onglet where annee_id=?",Integer.class,an));
        assertEquals(20,jdbc.queryForObject("select panneaux_puissance_totale from autre_immobilisation_onglet where annee_id=?",Integer.class,an));
        assertTrue(jdbc.queryForObject("select groupes_electrogenes_is_emission_connue from autre_immobilisation_onglet where annee_id=?",Boolean.class,an));
        String revision=jdbc.queryForObject("select revision::text from bilan_historique where entite_id=? and annee=2025",String.class,id);
        jdbc.update("update autre_immobilisation_onglet set groupes_electrogenes_is_emission_connue=false where annee_id=?",an);
        mvc.perform(delete(url+"/2025").param("revision",revision).param("annulerDonnees","true").header(AUTHORIZATION,token))
            .andExpect(status().isConflict());
        jdbc.update("update autre_immobilisation_onglet set groupes_electrogenes_is_emission_connue=true where annee_id=?",an);
        mvc.perform(delete(url+"/2025").param("revision",revision).param("annulerDonnees","true").header(AUTHORIZATION,token))
            .andExpect(status().isNoContent());
        assertEquals(0,jdbc.queryForObject("select count(*) from parking_voirie p join parking_voirie_onglet o on o.id=p.parking_voirie_onglet_id where o.annee_id=?",Integer.class,an));
        assertFalse(jdbc.queryForObject("select groupes_electrogenes_is_emission_connue from autre_immobilisation_onglet where annee_id=?",Boolean.class,an));
        assertEquals(0,jdbc.queryForObject("select trafic_cloud_utilisateur from numerique_onglet where annee_id=?",Integer.class,an));
    }
}

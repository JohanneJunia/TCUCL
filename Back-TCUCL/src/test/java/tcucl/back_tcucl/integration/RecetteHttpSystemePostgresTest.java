package tcucl.back_tcucl.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import tcucl.back_tcucl.entity.*;
import tcucl.back_tcucl.repository.*;
import tcucl.back_tcucl.service.EmailService;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Recette HTTP réelle : Tomcat, JWT, Spring Security, services, JPA/JDBC et PostgreSQL. */
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
        "app.JWT_KEY=cle-fictive-reservee-aux-tests-tcucl-0123456789",
        "spring.datasource.url=${TCUCL_TEST_JDBC_URL}",
        "spring.datasource.username=${TCUCL_TEST_DB_USER:postgres}",
        "spring.datasource.password=${TCUCL_TEST_DB_PASSWORD:}",
        "spring.flyway.enabled=true","spring.jpa.hibernate.ddl-auto=validate",
        "app.dev-mode=false","app.superadmin.email=bootstrap@example.invalid",
        "app.cors.allowed-origin=http://localhost:4200"
})
@EnabledIfEnvironmentVariable(named="TCUCL_TEST_JDBC_URL",matches="jdbc:postgresql:.+")
class RecetteHttpSystemePostgresTest {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired EntiteRepository entites;
    @Autowired UtilisateurRepository utilisateurs;
    @Autowired PasswordEncoder encoder;
    @Autowired TransactionTemplate transaction;
    @MockitoBean EmailService mail;
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final List<Long> entiteIds=new ArrayList<>(), compteIds=new ArrayList<>();
    private final String motDePasse="Recette-Temporaire-123!";

    private long creerEntite(){
        Entite e=new Entite("Recette HTTP "+UUID.randomUUID(),"EDUC_SUP");
        e.addAnnee(new Annee(2093));
        long id=entites.saveAndFlush(e).getId();
        entiteIds.add(id);return id;
    }
    private String creerCompte(long entite,boolean admin,boolean superadmin){
        String email=UUID.randomUUID()+"@example.invalid";
        long id=transaction.execute(s->{
            var e=entites.findById(entite).orElseThrow();
            var u=new Utilisateur("Recette","HTTP",encoder.encode(motDePasse),email,false,"USER",admin,superadmin,e);
            u.setPasswordChangedAt(Instant.now().minusSeconds(60));
            return utilisateurs.saveAndFlush(u).getId();
        });
        compteIds.add(id);return email;
    }
    private HttpResponse<byte[]> requete(String method,String chemin,String token,String type,byte[] bytes) throws Exception {
        var r=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+chemin)).timeout(Duration.ofSeconds(30));
        if(token!=null)r.header("Authorization","Bearer "+token);
        if(type!=null)r.header("Content-Type",type);
        r.method(method,bytes==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofByteArray(bytes));
        return client.send(r.build(),HttpResponse.BodyHandlers.ofByteArray());
    }
    private JsonNode contenu(HttpResponse<byte[]> r,int statut) throws Exception {
        assertEquals(statut,r.statusCode(),()->"HTTP "+r.statusCode()+" : "+new String(r.body(),StandardCharsets.UTF_8));
        return json.readTree(r.body());
    }
    private String connexion(String email) throws Exception {
        var r=requete("POST","/api/auth/connexion",null,"application/json",json.writeValueAsBytes(Map.of("email",email,"mdp",motDePasse)));
        String token=contenu(r,200).path("jeton").asText();
        assertFalse(token.isBlank());return token;
    }
    private void interdit(String chemin,String token) throws Exception {
        int statut=requete("GET",chemin,token,null,null).statusCode();
        assertTrue(statut==401||statut==403,chemin+" HTTP "+statut);
    }
    private byte[] classeur() throws IOException{
        String chemin=System.getenv("TCUCL_TEST_BILAN_XLSX");
        if(chemin!=null&&!chemin.isBlank())return Files.readAllBytes(Path.of(chemin));
        try(var in=getClass().getResourceAsStream("/bilans/junia-2025.xlsx")){
            org.junit.jupiter.api.Assumptions.assumeTrue(in!=null,"Classeur JUNIA 2025 absent (src/test/resources/bilans/junia-2025.xlsx ou TCUCL_TEST_BILAN_XLSX) : test ignoré.");return in.readAllBytes();
        }
    }
    private HttpResponse<byte[]> importer(String chemin,String token,byte[] classeur,String empreinte) throws Exception{
        String boundary="tcucl-"+UUID.randomUUID();
        var out=new ByteArrayOutputStream();
        out.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\"junia.xlsx\"\r\nContent-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(classeur);out.write("\r\n".getBytes(StandardCharsets.UTF_8));
        if(empreinte!=null)out.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\"empreinte\"\r\n\r\n"+empreinte+"\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8));
        return requete("POST",chemin,token,"multipart/form-data; boundary="+boundary,out.toByteArray());
    }

    @Test void recetteHistoriqueEtPermissionsSurServeurHttp() throws Exception {
        try {
            long a=creerEntite(),b=creerEntite();
            String admin=connexion(creerCompte(a,true,false)),lecteur=connexion(creerCompte(a,false,false)),
                    autre=connexion(creerCompte(b,true,false)),superadmin=connexion(creerCompte(b,true,true));
            String historique="/api/historiques/"+a, synthese="/api/synthese-eges/"+a+"?annee=2025";
            interdit(historique,null);interdit(historique,lecteur);interdit(historique,autre);
            assertEquals(200,requete("GET",historique,superadmin,null,null).statusCode());
            interdit("/api/synthese-eges/consolide?annee=2025",admin);
            var preflight=client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+historique+"/apercu"))
                .method("OPTIONS",HttpRequest.BodyPublishers.noBody()).header("Origin","http://localhost:4200")
                .header("Access-Control-Request-Method","POST").header("Access-Control-Request-Headers","authorization,content-type").build(),HttpResponse.BodyHandlers.discarding());
            assertEquals(200,preflight.statusCode());
            assertEquals("http://localhost:4200",preflight.headers().firstValue("Access-Control-Allow-Origin").orElse(""));
            byte[] bytes=classeur();
            assertEquals(403,importer(historique+"/apercu",autre,bytes,null).statusCode());
            var apercu=contenu(importer(historique+"/apercu",admin,bytes,null),200);
            assertTrue(apercu.path("anneeACreer").asBoolean());
            assertEquals(0,db.queryForObject("select count(*) from bilan_historique where entite_id=?",Integer.class,a));
            String empreinte=apercu.path("empreinte").asText();
            assertEquals(409,importer(historique+"/confirmer",admin,bytes,"perimee").statusCode());
            contenu(importer(historique+"/confirmer",admin,bytes,empreinte),201);
            assertEquals(409,importer(historique+"/confirmer",admin,bytes,empreinte).statusCode());
            assertEquals(3384.484,contenu(requete("GET",synthese,lecteur,null,null),200).path("bilanCarboneTotalGlobal").asDouble(),0.002);
            interdit(synthese,autre);interdit(historique+"/2025/source",autre);
            assertArrayEquals(bytes,requete("GET",historique+"/2025/source",admin,null,null).body());
            String scopes=historique+"/2025/reconciliation-scopes";
            interdit(scopes,null); interdit(scopes,lecteur); interdit(scopes,autre);
            var proposition=contenu(requete("GET",scopes,admin,null,null),200);
            assertTrue(proposition.path("proposition").path("eligible").asBoolean());
            String idHypothese="";
            for(var h:proposition.path("proposition").path("hypotheses")) {
                if(h.path("affectations").size()==1 && h.path("affectations").get(0).path("poste").asText().equals("DEPLACEMENTS_PROFESSIONNELS")
                    && h.path("affectations").get(0).path("secteur").asText().equals("Déplacements internationaux")) idHypothese=h.path("id").asText();
            }
            assertFalse(idHypothese.isBlank());
            var refus=Map.of("revision",proposition.path("revision").asText(),"hypotheseId",idHypothese,"motif","À analyser","refuser",true);
            var refuse=contenu(requete("POST",scopes,admin,"application/json",json.writeValueAsBytes(refus)),200);
            assertTrue(refuse.path("active").isNull());
            assertEquals("REFUSER",refuse.path("journal").get(0).path("action").asText());
            assertEquals(2669.484,contenu(requete("GET",synthese,lecteur,null,null),200).path("bilanCarboneTotalScope").asDouble(),0.002);
            var demande=Map.of("revision",refuse.path("revision").asText(),"hypotheseId",idHypothese,
                "motif","Validation de recette","confirmerAbsenceDoubleComptage",true,"annuler",false);
            for(String token:List.of(lecteur,autre)) assertEquals(403,requete("POST",scopes,token,"application/json",json.writeValueAsBytes(demande)).statusCode());
            var corrige=contenu(requete("POST",scopes,admin,"application/json",json.writeValueAsBytes(demande)),200);
            assertEquals(715,corrige.path("active").path("montant").asDouble(),0.001);
            assertEquals(3384.484,contenu(requete("GET",synthese,lecteur,null,null),200).path("bilanCarboneTotalScope").asDouble(),0.002);
            var annulation=Map.of("revision",corrige.path("revision").asText(),"motif","Retour archive","annuler",true);
            assertEquals(200,requete("POST",scopes,superadmin,"application/json",json.writeValueAsBytes(annulation)).statusCode());
            assertEquals(2669.484,contenu(requete("GET",synthese,lecteur,null,null),200).path("bilanCarboneTotalScope").asDouble(),0.002);
            assertArrayEquals(bytes,requete("GET",historique+"/2025/source",admin,null,null).body());
            var export=requete("GET","/api/synthese-eges/"+a+"/export-excel?annee=2025",lecteur,null,null);
            assertEquals(200,export.statusCode());
            try(var wb=new XSSFWorkbook(new ByteArrayInputStream(export.body()))){assertTrue(wb.getNumberOfSheets()>=2);}
            long general=db.queryForObject("select g.id from general_onglet g join annee n on n.id=g.annee_id where n.entite_id=? and n.annee_valeur=2025",Long.class,a);
            assertEquals(4112,contenu(requete("GET","/api/generalOnglet/"+general,lecteur,null,null),200).path("nbEtudiant").asInt());
            interdit("/api/generalOnglet/"+general,autre);
            var comparaison=contenu(requete("GET",historique+"/2025/recalcul",admin,null,null),200);
            String revision=comparaison.path("revision").asText();
            var facteur=streamPropositionVerre(comparaison);
            assertNotNull(facteur,"Facteur Verre récupérable attendu");
            assertEquals(639d,facteur.path("facteur").path("valeur").asDouble(),0.001);
            String endpoint=historique+"/2025/facteurs-recalcul";
            var demandeFacteur=Map.of("revision",revision,"ids",List.of(facteur.path("id").asText()),"motif","Validation de recette","confirmer",true);
            int nbFacteurs=db.queryForObject("select count(*) from facteurs_emission",Integer.class);
            assertEquals(403,requete("POST",endpoint,autre,"application/json",json.writeValueAsBytes(demandeFacteur)).statusCode());
            var apres=contenu(requete("POST",endpoint,admin,"application/json",json.writeValueAsBytes(demandeFacteur)),200);
            assertEquals(1,apres.path("facteursValides").size());
            assertNull(streamPropositionVerre(apres));
            assertEquals(10.224d,apres.path("recalcul").path("dechetGlobal").asDouble()-comparaison.path("recalcul").path("dechetGlobal").asDouble(),0.001);
            assertTrue(apres.path("rapport").path("anomaliesExcel").toString().contains("DECHETS!B11"));
            assertEquals(nbFacteurs,db.queryForObject("select count(*) from facteurs_emission",Integer.class));
            assertFalse(apres.path("rapport").path("activationPossible").asBoolean());
            assertEquals(409,requete("POST",endpoint,admin,"application/json",json.writeValueAsBytes(demandeFacteur)).statusCode());
            revision=apres.path("revision").asText();
            assertFalse(comparaison.path("rapport").path("activationPossible").asBoolean());
            assertEquals(10,comparaison.path("rapport").path("secteurs").size());
            assertEquals(409,requete("PUT",historique+"/2025/source-synthese?source=RECALCUL&revision="+revision,admin,null,null).statusCode());
            assertEquals(200,requete("PATCH","/api/generalOnglet/"+general,lecteur,"application/json",json.writeValueAsBytes(Map.of("nbEtudiant",4200))).statusCode());
            assertEquals(4511,contenu(requete("GET",synthese,lecteur,null,null),200).path("effectifTotal").asInt());
            revision=contenu(requete("GET",historique+"/2025/suppression",admin,null,null),200).path("revision").asText();
            assertEquals(409,requete("DELETE",historique+"/2025?revision="+revision+"&annulerDonnees=true",admin,null,null).statusCode());
            assertEquals(4200,db.queryForObject("select nb_etudiant from general_onglet where id=?",Integer.class,general));
            assertEquals(200,requete("PATCH","/api/generalOnglet/"+general,lecteur,"application/json",json.writeValueAsBytes(Map.of("nbEtudiant",4112))).statusCode());
            assertEquals(204,requete("DELETE",historique+"/2025?revision="+revision+"&annulerDonnees=true",admin,null,null).statusCode());
            assertEquals(404,requete("GET",historique+"/2025/source",admin,null,null).statusCode());
            assertEquals(0,db.queryForObject("select count(*) from bilan_historique where entite_id in (?,?)",Integer.class,a,b));
        } finally {
            // Nettoyage limité aux identifiants créés par cette recette.
            transaction.executeWithoutResult(s->{
                for(long id:entiteIds)db.update("delete from bilan_historique where entite_id=?",id);
                for(long id:compteIds)utilisateurs.deleteById(id);
                utilisateurs.flush();
                for(long id:entiteIds)entites.deleteById(id);
                entites.flush();
            });
        }
    }
    private JsonNode streamPropositionVerre(JsonNode comparaison) {
        for(var p:comparaison.path("facteurs")) if(p.path("demande").path("categorie").asText().equals("Verre")
            && p.path("demande").path("unite").asText().equals("produit")&&!p.path("facteur").isNull())return p;
        return null;
    }
}

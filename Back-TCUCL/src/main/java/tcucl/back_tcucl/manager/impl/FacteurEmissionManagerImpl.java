package tcucl.back_tcucl.manager.impl;

import org.springframework.stereotype.Component;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.exceptionPersonnalisee.NonTrouveGeneralCustomException;
import tcucl.back_tcucl.manager.FacteurEmissionManager;
import tcucl.back_tcucl.repository.FacteurEmissionRepository;

@Component
public class FacteurEmissionManagerImpl implements FacteurEmissionManager {

    public final FacteurEmissionRepository facteurEmissionRepository;

    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    public FacteurEmissionManagerImpl(FacteurEmissionRepository facteurEmissionRepository,
                                      org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.facteurEmissionRepository = facteurEmissionRepository;
        this.jdbc = jdbc;
    }

    @Override
    public java.util.List<FacteurEmission> facteursDeAnnee(int annee) {
        return facteurEmissionRepository.findAllByAnneeValiditeOrderByCategorieAscTypeAscUniteAsc(annee);
    }

    @Override
    public Integer anneeEffective(int annee) {
        return facteurEmissionRepository.anneeEffective(annee);
    }

    @Override
    public tcucl.back_tcucl.dto.ReferentielFacteursDto.Fichier fichierDeAnnee(int annee) {
        return jdbc.query("select nom_fichier, importe_le, empreinte from facteur_import_annuel where annee = ?",
                (rs, row) -> new tcucl.back_tcucl.dto.ReferentielFacteursDto.Fichier(
                        rs.getString(1), rs.getTimestamp(2).toInstant(), rs.getString(3)), annee)
                .stream().findFirst().orElse(null);
    }

    @Override
    public void verrouillerAnnee(int annee) {
        // Verrou transactionnel PostgreSQL, partagé par toutes les instances du backend.
        jdbc.queryForList("select pg_advisory_xact_lock(?, ?)", 42042, annee);
    }

    @Override
    public void enregistrerFichier(int annee, String nom, byte[] contenu, String empreinte) {
        jdbc.update("""
                insert into facteur_import_annuel(annee, nom_fichier, importe_le, empreinte, contenu)
                values (?, ?, clock_timestamp(), ?, ?)
                on conflict (annee) do update set nom_fichier=excluded.nom_fichier,
                    importe_le=excluded.importe_le, empreinte=excluded.empreinte, contenu=excluded.contenu
                """, annee, nom, empreinte, contenu);
    }
    @Override
    public void deleteByAnneeValidite(int annee){
        facteurEmissionRepository.deleteByAnneeValidite(annee);
        facteurEmissionRepository.flush();
    }

    @Override
    public void save(FacteurEmission facteurEmission){
        facteurEmissionRepository.save(facteurEmission);
    }

    @Override
    public FacteurEmission findByCategorieAndTypeAndUnite(int annee, String categorie, String type, String unite){
        return facteurEmissionRepository.findByCategorieAndTypeAndUnite(annee, categorie, type, unite)
                .orElseThrow(() -> new NonTrouveGeneralCustomException("Ce facteur d'emission n'existe pas" +
                        " pour la categorie : " + categorie + ", le type : " + type + " et l'unité : " + unite));
    }

    @Override
    public FacteurEmission findByCategorieAndType(int annee, String categorie, String type) {
        return facteurEmissionRepository.findByCategorieAndType(annee, categorie, type)
                .orElseThrow(() -> new NonTrouveGeneralCustomException("Ce facteur d'emission n'existe pas" +
                        " pour la categorie : " + categorie + " et le type : " + type));
    }
}

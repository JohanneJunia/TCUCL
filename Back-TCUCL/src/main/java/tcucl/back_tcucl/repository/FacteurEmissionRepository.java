package tcucl.back_tcucl.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;

import java.util.Optional;

@Repository
public interface FacteurEmissionRepository extends JpaRepository<FacteurEmission, Long> {

    @org.springframework.data.jpa.repository.Query("select f from FacteurEmission f where f.anneeValidite = (select max(v.anneeValidite) from FacteurEmission v where v.anneeValidite <= ?1) and f.categorie = ?2 and f.type = ?3 and f.unite = ?4")
    Optional<FacteurEmission> findByCategorieAndTypeAndUnite(int annee, String categorie, String type, String unite);
    @org.springframework.data.jpa.repository.Query("select f from FacteurEmission f where f.anneeValidite = (select max(v.anneeValidite) from FacteurEmission v where v.anneeValidite <= ?1) and f.categorie = ?2 and f.type = ?3")
    Optional<FacteurEmission> findByCategorieAndType(int annee, String categorie, String type);

    java.util.List<FacteurEmission> findAllByAnneeValiditeOrderByCategorieAscTypeAscUniteAsc(int annee);

    @org.springframework.data.jpa.repository.Query("select max(f.anneeValidite) from FacteurEmission f where f.anneeValidite <= :annee")
    Integer anneeEffective(@org.springframework.data.repository.query.Param("annee") int annee);

    void deleteByAnneeValidite(int annee);

}

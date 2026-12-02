package tcucl.back_tcucl.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tcucl.back_tcucl.entity.onglet.dechet.CategorieDechet;

public interface CategorieDechetRepository extends JpaRepository<CategorieDechet, String> {}

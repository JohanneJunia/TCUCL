package tcucl.back_tcucl.unitaire;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tcucl.back_tcucl.dto.onglet.dechet.DechetOngletDto;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.entity.onglet.dechet.CategorieDechet;
import tcucl.back_tcucl.entity.onglet.dechet.DechetOnglet;
import tcucl.back_tcucl.manager.impl.onglet.DechetOngletManagerImpl;
import tcucl.back_tcucl.repository.CategorieDechetRepository;
import tcucl.back_tcucl.repository.onglet.DechetOngletRepository;
import tcucl.back_tcucl.service.FacteurEmissionService;
import tcucl.back_tcucl.service.impl.onglet.DechetOngletServiceImpl;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DechetsReglesTest {
    private final DechetOngletRepository onglets = mock(DechetOngletRepository.class);
    private final CategorieDechetRepository categories = mock(CategorieDechetRepository.class);
    private final FacteurEmissionService facteurs = mock(FacteurEmissionService.class);
    private final DechetOnglet onglet = new Annee(2026).getDechetOnglet();
    private final DechetOngletServiceImpl service =
            new DechetOngletServiceImpl(new DechetOngletManagerImpl(onglets), facteurs, categories);

    @BeforeEach
    void chargerOnglet() {
        when(onglets.findById(1L)).thenReturn(Optional.of(onglet));
    }

    @ParameterizedTest
    @ValueSource(doubles = {-1d, Double.NaN, Double.POSITIVE_INFINITY})
    void refuseUneQuantiteInvalideAvantSauvegarde(double quantite) {
        onglet.getQuantites().put("BIO_COMPOST", 5d);
        var dto = new DechetOngletDto();
        dto.quantites = Map.of("BIO_COMPOST", quantite);

        assertThatIllegalArgumentException().isThrownBy(() -> service.updateDechetOngletPartiel(1L, dto));
        assertThat(onglet.getQuantites()).containsEntry("BIO_COMPOST", 5d);
        verify(onglets, never()).save(any(DechetOnglet.class));
    }

    @Test
    void metUneCategorieAZeroSansEffacerCellesQuiSontOmises() {
        onglet.getQuantites().putAll(Map.of("BIO_COMPOST", 5d, "DANG_INCIN", 3d));
        var dto = new DechetOngletDto();
        dto.quantites = Map.of("BIO_COMPOST", 0d);

        service.updateDechetOngletPartiel(1L, dto);

        assertThat(onglet.getQuantites()).containsExactlyInAnyOrderEntriesOf(
                Map.of("BIO_COMPOST", 0d, "DANG_INCIN", 3d));
        verify(onglets).save(onglet);
    }

    @Test
    void uneQuantiteAZeroNeNecessitePasDeFacteurPourLaCategorie() {
        onglet.getQuantites().put("BIO_COMPOST", 0d);
        when(facteurs.findByCategorieAndTypeAndUnite(eq(2026), anyString(), anyString(), anyString()))
                .thenReturn(facteurSansIdentifiant());

        var resultat = service.getDechetResultat(1L);

        assertThat(resultat.getTotalProduit()).isZero();
        assertThat(resultat.getTotalEvite()).isZero();
        verifyNoInteractions(categories, facteurs);
    }

    @Test
    void expliqueQuelFacteurManquePourUneCategorieRenseignee() {
        onglet.getQuantites().put("BIO_COMPOST", 5d);
        var categorie = mock(CategorieDechet.class);
        when(categorie.getCategorie()).thenReturn("Biodéchets");
        when(categorie.getTraitement()).thenReturn("Compostage");
        when(categories.findById("BIO_COMPOST")).thenReturn(Optional.of(categorie));
        when(facteurs.findByCategorieAndTypeAndUnite(eq(2026), anyString(), anyString(), anyString()))
                .thenReturn(facteurSansIdentifiant());

        assertThatIllegalStateException().isThrownBy(() -> service.getDechetResultat(1L))
                .withMessageContaining("Biodéchets / Compostage / produit");
    }

    private FacteurEmission facteurSansIdentifiant() {
        var facteur = new FacteurEmission();
        facteur.setFacteurEmission(0f);
        return facteur;
    }
}

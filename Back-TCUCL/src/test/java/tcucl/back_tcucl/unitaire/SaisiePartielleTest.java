package tcucl.back_tcucl.unitaire;

import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.dto.onglet.general.GeneralOngletDto;
import tcucl.back_tcucl.dto.onglet.mobiliteDomicileTravail.MobiliteDomicileTravailOngletDto;
import tcucl.back_tcucl.entity.onglet.GeneralOnglet;
import tcucl.back_tcucl.entity.onglet.MobiliteDomicileTravailOnglet;
import tcucl.back_tcucl.manager.impl.onglet.GeneralOngletManagerImpl;
import tcucl.back_tcucl.manager.impl.onglet.MobiliteDomicileTravailOngletManagerImpl;
import tcucl.back_tcucl.repository.onglet.GeneralOngletRepository;
import tcucl.back_tcucl.repository.onglet.MobiliteDomicileTravailOngletRepository;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SaisiePartielleTest {
    @Test
    void generalAccepteUnEffectifNulEtLaReouverture() {
        var depot = mock(GeneralOngletRepository.class);
        var onglet = new GeneralOnglet();
        onglet.setEstTermine(true);
        onglet.setNbEtudiant(40);
        onglet.setNbSalarie(12);
        when(depot.findById(1L)).thenReturn(Optional.of(onglet));
        var dto = new GeneralOngletDto();
        dto.setEstTermine(false);
        dto.setNbEtudiant(0);

        new GeneralOngletManagerImpl(depot).updateGeneralOngletPartiel(1L, dto);

        assertThat(onglet.getNbEtudiant()).isZero();
        assertThat(onglet.getNbSalarie()).isEqualTo(12);
        assertThat(onglet.getEstTermine()).isFalse();
        verify(depot).save(onglet);
    }

    @Test
    void mobiliteRemplaceUnKilometrageParZeroEtConserveLaSaisieDeLAutrePopulation() {
        var depot = mock(MobiliteDomicileTravailOngletRepository.class);
        var onglet = new MobiliteDomicileTravailOnglet();
        onglet.setVoitureHybrideSalarieKm(50);
        onglet.setVoitureHybrideEtudiantKm(30);
        when(depot.findById(1L)).thenReturn(Optional.of(onglet));
        var dto = new MobiliteDomicileTravailOngletDto();
        dto.setVoitureHybrideSalarieKm(0);

        new MobiliteDomicileTravailOngletManagerImpl(depot).updateMobiliteDomicileTravailOngletPartiel(1L, dto);

        assertThat(onglet.getVoitureHybrideSalarieKm()).isZero();
        assertThat(onglet.getVoitureHybrideEtudiantKm()).isEqualTo(30);
        verify(depot).save(onglet);
    }
}

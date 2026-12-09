package tcucl.back_tcucl.unitaire;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.dto.onglet.energie.EnergieOngletDto;
import tcucl.back_tcucl.entity.onglet.energie.EnergieOnglet;
import tcucl.back_tcucl.manager.impl.onglet.EnergieOngletManagerImpl;
import tcucl.back_tcucl.repository.onglet.EnergieOngletRepository;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class MiseAJourEnergieTest {
    private final EnergieOngletRepository depot = mock(EnergieOngletRepository.class);
    private final EnergieOnglet onglet = new EnergieOnglet();
    private final EnergieOngletManagerImpl manager = new EnergieOngletManagerImpl(depot);

    @BeforeEach
    void preparerUnOngletTermine() {
        onglet.setEstTermine(true);
        onglet.setConsoGaz(120f);
        when(depot.findById(1L)).thenReturn(Optional.of(onglet));
    }

    @Test
    void peutModifierLaConsommationSansRenvoyerLeStatut() {
        var dto = new EnergieOngletDto();
        dto.setConsoGaz(37f);

        manager.updateEnergieOngletPartiel(1L, dto);

        assertThat(onglet.getEstTermine()).isTrue();
        assertThat(onglet.getConsoGaz()).isEqualTo(37f);
    }

    @Test
    void unFalseExpliciteRouvreUnOngletTermine() {
        var dto = new EnergieOngletDto();
        dto.setEstTermine(false);

        manager.updateEnergieOngletPartiel(1L, dto);

        assertThat(onglet.getEstTermine()).isFalse();
        assertThat(onglet.getConsoGaz()).isEqualTo(120f);
    }
}

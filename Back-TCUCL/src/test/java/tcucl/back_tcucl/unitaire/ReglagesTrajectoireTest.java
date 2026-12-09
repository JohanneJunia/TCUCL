package tcucl.back_tcucl.unitaire;

import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.dto.TrajectoireDto;
import tcucl.back_tcucl.dto.TrajectoirePosteReglageDto;
import tcucl.back_tcucl.entity.Entite;
import tcucl.back_tcucl.entity.Trajectoire;
import tcucl.back_tcucl.repository.AnneeRepository;
import tcucl.back_tcucl.repository.EntiteRepository;
import tcucl.back_tcucl.repository.TrajectoireRepository;
import tcucl.back_tcucl.service.SyntheseEGESService;
import tcucl.back_tcucl.service.impl.TrajectoireServiceImpl;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReglagesTrajectoireTest {
    private final EntiteRepository entites = mock(EntiteRepository.class);
    private final TrajectoireRepository trajectoires = mock(TrajectoireRepository.class);
    private final TrajectoireServiceImpl service = new TrajectoireServiceImpl(
            trajectoires, entites, mock(AnneeRepository.class), mock(SyntheseEGESService.class));

    @Test
    void remplaceLesAnciensReglagesEtBorneLesPourcentages() {
        var entite = new Entite("Campus", "Formation");
        entite.setId(1L);
        var existante = new Trajectoire(entite, 2025, 2026, 10f);
        existante.getPosteReductions().put("ancien", 40);
        when(entites.findById(1L)).thenReturn(Optional.of(entite));
        when(trajectoires.findFirstByEntite_IdOrderByIdDesc(1L)).thenReturn(Optional.of(existante));
        when(trajectoires.save(existante)).thenReturn(existante);
        var dto = new TrajectoireDto(1L, 2026, 2030, 30f, true, List.of(
                new TrajectoirePosteReglageDto("energie", 120),
                new TrajectoirePosteReglageDto("dechets", -20),
                new TrajectoirePosteReglageDto("numérique", null),
                new TrajectoirePosteReglageDto(" ", 25)));

        var resultat = service.upsert(1L, dto);

        assertThat(existante.getPosteReductions()).containsExactlyInAnyOrderEntriesOf(
                Map.of("energie", 100, "dechets", 0, "numérique", 0));
        assertThat(resultat.getReferenceYear()).isEqualTo(2026);
        assertThat(resultat.getTargetYear()).isEqualTo(2030);
        assertThat(resultat.getTargetPercentage()).isEqualTo(30f);
        assertThat(resultat.getLockGlobal()).isTrue();
        verify(trajectoires).save(existante);
    }

    @Test
    void laPropagationSansTrajectoireGlobaleRefuseTouteSauvegardeDeTrajectoire() {
        var globale = new Entite();
        globale.setId(99L);
        when(entites.findFirstByType(anyString())).thenReturn(Optional.of(globale));

        assertThatIllegalStateException().isThrownBy(service::propagateGlobalToAll)
                .withMessageContaining("Aucune trajectoire globale");
        verify(entites, never()).findAll();
        verify(trajectoires, never()).save(any(Trajectoire.class));
    }
}

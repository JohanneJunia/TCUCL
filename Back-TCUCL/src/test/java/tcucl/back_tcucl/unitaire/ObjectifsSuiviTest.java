package tcucl.back_tcucl.unitaire;

import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;
import tcucl.back_tcucl.entity.Annee;
import tcucl.back_tcucl.entity.Trajectoire;
import tcucl.back_tcucl.repository.AnneeRepository;
import tcucl.back_tcucl.repository.EntiteRepository;
import tcucl.back_tcucl.repository.TrajectoireRepository;
import tcucl.back_tcucl.service.SyntheseEGESService;
import tcucl.back_tcucl.service.impl.OutilSuiviServiceImpl;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ObjectifsSuiviTest {
    private final AnneeRepository annees = mock(AnneeRepository.class);
    private final TrajectoireRepository trajectoires = mock(TrajectoireRepository.class);
    private final SyntheseEGESService syntheses = mock(SyntheseEGESService.class);
    private final OutilSuiviServiceImpl service = new OutilSuiviServiceImpl(annees, syntheses, trajectoires, mock(EntiteRepository.class));

    @Test
    void interpoleLObjectifGlobalEtLaisseVideLeRealiseDesAnneesSansSaisie() {
        trajectoire(2026, 2028);
        when(annees.findByEntiteId(1L)).thenReturn(List.of(new Annee(2026)));
        var bilan = new SyntheseEGESResultatDto();
        bilan.setEffectifTotal(10);
        bilan.setBilanCarboneTotalParUsager(100f);
        when(syntheses.getSyntheseEGESResultat(1L, 2026)).thenReturn(bilan);

        var resultat = service.loadForEntite(1L);

        assertThat(resultat.getReal().getYears()).containsExactly(2026, 2027, 2028);
        assertThat(resultat.getReal().getObjectif()).containsExactly(100f, 85f, 70f);
        assertThat(resultat.getReal().getRealise()).containsExactly(100f, null, null);
        assertThat(resultat.getIssuesByYear()).containsKeys(2027, 2028);
        verify(syntheses, never()).getSyntheseEGESResultat(1L, 2027);
    }

    @Test
    void uneAnneeDeReferenceIntrouvableProduitUnAvertissementEtAucunObjectifGlobal() {
        trajectoire(2026, 2028);
        when(annees.findByEntiteId(1L)).thenReturn(List.of(new Annee(2027)));

        var resultat = service.loadForEntite(1L);

        assertThat(resultat.getWarnings()).anyMatch(message -> message.contains("2026") && message.contains("introuvable"));
        assertThat(resultat.getReal().getObjectif()).hasSize(3).allMatch(valeur -> valeur == null);
        verify(syntheses, never()).getSyntheseEGESResultat(1L, 2026);
    }

    private void trajectoire(int reference, int cible) {
        var trajectoire = new Trajectoire();
        trajectoire.setReferenceYear(reference);
        trajectoire.setTargetYear(cible);
        trajectoire.setTargetPercentage(30f);
        when(trajectoires.findFirstByEntite_IdOrderByIdDesc(1L)).thenReturn(Optional.of(trajectoire));
    }
}

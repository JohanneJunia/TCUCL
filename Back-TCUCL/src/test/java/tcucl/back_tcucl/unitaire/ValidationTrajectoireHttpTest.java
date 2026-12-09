package tcucl.back_tcucl.unitaire;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import tcucl.back_tcucl.controller.TrajectoireController;
import tcucl.back_tcucl.dto.TrajectoireDto;
import tcucl.back_tcucl.dto.TrajectoirePosteReglageDto;
import tcucl.back_tcucl.service.TrajectoireService;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ValidationTrajectoireHttpTest {
    private final TrajectoireService service = mock(TrajectoireService.class);
    private final TrajectoireController controller = new TrajectoireController(service);

    @Test
    void uneAnneeCibleAnterieureALaReferenceEstRefuseeAvantSauvegarde() {
        var dto = new TrajectoireDto(5L, 2030, 2029, 25f);

        assertThat(controller.upsert(5L, dto).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 101})
    void uneReductionParPosteHorsBornesEstRefuseeAvantSauvegarde(int pourcentage) {
        var dto = new TrajectoireDto(5L, 2026, 2030, 25f, false,
                List.of(new TrajectoirePosteReglageDto("energie", pourcentage)));

        assertThat(controller.upsert(5L, dto).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(service);
    }

    @Test
    void lentiteDeLaRoutePrimeSurCelleDuCorps() {
        var dto = new TrajectoireDto(99L, 2026, 2030, 25f);
        when(service.upsert(5L, dto)).thenReturn(dto);

        var reponse = controller.upsert(5L, dto);

        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(dto.getEntiteId()).isEqualTo(5L);
        verify(service).upsert(5L, dto);
    }
}

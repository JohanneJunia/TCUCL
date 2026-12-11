package tcucl.back_tcucl.unitaire;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import tcucl.back_tcucl.dto.onglet.achat.AchatOngletDto;
import tcucl.back_tcucl.dto.onglet.energie.EnergieOngletDto;
import tcucl.back_tcucl.dto.onglet.general.GeneralOngletDto;
import tcucl.back_tcucl.dto.onglet.dechet.DechetOngletDto;
import tcucl.back_tcucl.dto.onglet.batimentImmobilisationMobilier.BatimentExistantOuNeufConstruitDto;
import static org.assertj.core.api.Assertions.assertThat;

class EffacementPatchLot2Test {
    final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    @Test void nullNumeriqueEffaceMaisChampAbsentPreserve() throws Exception {
        var dto = json.readValue("{\"consoGaz\":null,\"note\":null}", EnergieOngletDto.class);
        assertThat(dto.getConsoGaz()).isZero();
        assertThat(dto.getConsoEau()).isNull();
        assertThat(dto.getNote()).isEmpty();
        assertThat(json.readValue("{\"nbEtudiant\":null}", GeneralOngletDto.class).getNbEtudiant()).isZero();
    }

    @Test void patchAchatImbriqueNeRemetPasLesAutresServicesAZero() throws Exception {
        var dto = json.readValue("{\"achatConsommable\":{\"papier_nb\":null}}", AchatOngletDto.class);
        var achats = dto.getAchatConsommable();
        assertThat(achats.getPapier_nb()).isZero();
        assertThat(achats.getService_Enseignement()).isNull();
        assertThat(dto.getAchatTextile()).isNull();
    }

    @Test void quantiteDechetDynamiqueVideDevientZero() throws Exception {
        var dto = json.readValue("{\"quantites\":{\"BIO_COMPOST\":null}}", DechetOngletDto.class);
        assertThat(dto.quantites).containsEntry("BIO_COMPOST", 0d).doesNotContainKey("DANG_INCIN");
    }

    @Test void dateOptionnelleDistingueNullExpliciteEtAbsence() throws Exception {
        var dto = json.readValue("{\"dateDerniereGrosseRenovation\":null}", BatimentExistantOuNeufConstruitDto.class);
        assertThat(dto.isDateDerniereGrosseRenovationPresente()).isTrue();
        assertThat(dto.getDateDerniereGrosseRenovation()).isNull();
        assertThat(dto.isDateConstructionPresente()).isFalse();
        assertThat(json.writeValueAsString(dto)).doesNotContain("Presente");
    }

    @Test void fractionCloudVideResteAbsenteEtNeDevientPasZeroPourcent() throws Exception {
        var dto = json.readValue("{\"partTraficFranceEtranger\":null}", tcucl.back_tcucl.dto.onglet.numerique.NumeriqueOngletDto.class);
        assertThat(dto.isPartTraficFranceEtrangerPresente()).isTrue();
        assertThat(dto.getPartTraficFranceEtranger()).isNull();
    }
}

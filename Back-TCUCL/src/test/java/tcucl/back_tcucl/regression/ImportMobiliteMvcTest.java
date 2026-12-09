package tcucl.back_tcucl.regression;

import jakarta.validation.Validator;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tcucl.back_tcucl.controller.onglet.MobInternationalOngletController;
import tcucl.back_tcucl.entity.onglet.mobInternationale.MobInternationalOnglet;
import tcucl.back_tcucl.manager.MobInternationalOngletManager;
import tcucl.back_tcucl.service.FacteurEmissionService;
import tcucl.back_tcucl.service.impl.onglet.MobInternationalOngletServiceImpl;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ImportMobiliteMvcTest {
    private static final String URL = "/api/mobInternationaleOnglet/12/import-voyage";
    private final MobInternationalOngletManager manager = mock(MobInternationalOngletManager.class);
    private final MobInternationalOnglet onglet = new MobInternationalOnglet();
    private MockMvc mvc;

    @BeforeEach
    void preparerImport() {
        var service = new MobInternationalOngletServiceImpl(manager, mock(FacteurEmissionService.class));
        var validator = mock(Validator.class);
        when(validator.validate(onglet)).thenReturn(Set.of());
        ReflectionTestUtils.setField(service, "validator", validator);
        when(manager.getMobInternationalOngletById(12L)).thenReturn(onglet);
        mvc = MockMvcBuilders.standaloneSetup(new MobInternationalOngletController(service)).build();
    }

    @Test
    void unClasseurValideRenvoieUnRapportEtDemandeLaSauvegarde() throws Exception {
        mvc.perform(multipart(URL).file(classeur("Belgique")).param("rajouter", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("1 ligne(s) importée(s)")));

        assertEquals(1, onglet.getVoyages().size());
        verify(manager).save(onglet);
    }

    @Test
    void unClasseurSansDestinationReconnueRenvoie400SansSauvegarde() throws Exception {
        mvc.perform(multipart(URL).file(classeur("Destination fictive")))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Aucune ligne importable")));

        verify(manager, never()).save(any());
    }

    private MockMultipartFile classeur(String destination) throws IOException {
        try (var workbook = new XSSFWorkbook(); var sortie = new ByteArrayOutputStream()) {
            var ligne = workbook.createSheet().createRow(3);
            ligne.createCell(0).setCellValue(destination);
            ligne.createCell(7).setCellValue(3);
            workbook.write(sortie);
            return new MockMultipartFile("file", "mobilite.xlsx", "application/octet-stream", sortie.toByteArray());
        }
    }
}

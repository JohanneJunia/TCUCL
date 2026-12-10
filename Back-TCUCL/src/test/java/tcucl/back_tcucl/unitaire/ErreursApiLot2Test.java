package tcucl.back_tcucl.unitaire;

import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tcucl.back_tcucl.controller.GestionnaireErreurController;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ErreursApiLot2Test {
    @RestController static class Controleur {
        @GetMapping("/erreur") public void erreur() { throw new IllegalStateException("SQL secret JDBC"); }
        @PostMapping("/json") public void json(@RequestBody java.util.Map<String,Object> dto) {}
    }
    @Test void erreurInterneNeFuitPas() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new Controleur()).setControllerAdvice(new GestionnaireErreurController()).build();
        mvc.perform(get("/erreur")).andExpect(status().isInternalServerError())
            .andExpect(content().string(tcucl.back_tcucl.Constante.ERREUR_INTERNE));
    }
    @Test void jsonMalformeNeFuitPas() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new Controleur()).setControllerAdvice(new GestionnaireErreurController()).build();
        mvc.perform(post("/json").contentType("application/json").content("{secret"))
            .andExpect(status().isBadRequest()).andExpect(content().string("JSON invalide : vérifiez les types et le format des champs."));
    }
}

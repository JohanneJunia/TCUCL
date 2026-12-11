package tcucl.back_tcucl.dto.onglet.mobiliteDomicileTravail;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import tcucl.back_tcucl.entity.onglet.MobiliteDomicileTravailOnglet;

@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class MobiliteDomicileTravailOngletDto {

    private Long id;
    private Boolean estTermine;
    private String note;

    private Integer voitureThermiqueEtudiantKm;
    private Integer voitureElectriqueEtudiantKm;
    private Integer voitureHybrideEtudiantKm;
    private Integer motoEtudiantKm;
    private Integer trainRegionalEtudiantKm;
    private Integer busEtudiantKm;
    private Integer metroTramwayEtudiantKm;
    private Integer veloEtudiantKm;
    private Integer trottinetteElectriqueEtudiantKm;
    private Integer veloElectriqueEtudiantKm;
    private Integer marcheAPiedEtudiantKm;
    private Integer nbJoursDeplacementEtudiant;

    private Integer voitureThermiqueSalarieKm;
    private Integer voitureElectriqueSalarieKm;
    private Integer voitureHybrideSalarieKm;
    private Integer motoSalarieKm;
    private Integer trainRegionalSalarieKm;
    private Integer busSalarieKm;
    private Integer metroTramwaySalarieKm;
    private Integer veloSalarieKm;
    private Integer trottinetteElectriqueSalarieKm;
    private Integer veloElectriqueSalarieKm;
    private Integer marcheAPiedSalarieKm;
    private Integer nbJoursDeplacementSalarie;


    public MobiliteDomicileTravailOngletDto() {
    }

    public MobiliteDomicileTravailOngletDto(MobiliteDomicileTravailOnglet entity) {
        this.id = entity.getId();
        this.estTermine = entity.getEstTermine();
        this.note = entity.getNote();
        this.voitureThermiqueEtudiantKm = entity.getVoitureThermiqueEtudiantKm();
        this.voitureElectriqueEtudiantKm = entity.getVoitureElectriqueEtudiantKm();
        this.voitureHybrideEtudiantKm = entity.getVoitureHybrideEtudiantKm();
        this.motoEtudiantKm = entity.getMotoEtudiantKm();
        this.trainRegionalEtudiantKm = entity.getTrainRegionalEtudiantKm();
        this.busEtudiantKm = entity.getBusEtudiantKm();
        this.metroTramwayEtudiantKm = entity.getMetroTramwayEtudiantKm();
        this.veloEtudiantKm = entity.getVeloEtudiantKm();
        this.trottinetteElectriqueEtudiantKm = entity.getTrottinetteElectriqueEtudiantKm();
        this.veloElectriqueEtudiantKm = entity.getVeloElectriqueEtudiantKm();
        this.marcheAPiedEtudiantKm = entity.getMarcheAPiedEtudiantKm();
        this.nbJoursDeplacementEtudiant = entity.getNbJoursDeplacementEtudiant();
        this.voitureThermiqueSalarieKm = entity.getVoitureThermiqueSalarieKm();
        this.voitureElectriqueSalarieKm = entity.getVoitureElectriqueSalarieKm();
        this.voitureHybrideSalarieKm = entity.getVoitureHybrideSalarieKm();
        this.motoSalarieKm = entity.getMotoSalarieKm();
        this.trainRegionalSalarieKm = entity.getTrainRegionalSalarieKm();
        this.busSalarieKm = entity.getBusSalarieKm();
        this.metroTramwaySalarieKm = entity.getMetroTramwaySalarieKm();
        this.veloSalarieKm = entity.getVeloSalarieKm();
        this.trottinetteElectriqueSalarieKm = entity.getTrottinetteElectriqueSalarieKm();
        this.veloElectriqueSalarieKm = entity.getVeloElectriqueSalarieKm();
        this.marcheAPiedSalarieKm = entity.getMarcheAPiedSalarieKm();
        this.nbJoursDeplacementSalarie = entity.getNbJoursDeplacementSalarie();

    }





    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Boolean getEstTermine() {
        return estTermine;
    }

    public void setEstTermine(Boolean estTermine) {
        this.estTermine = estTermine;
    }

    public String getNote() {
        return note;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setNote(String note) {
        this.note = note;
    }

    public Integer getVoitureThermiqueEtudiantKm() {
        return voitureThermiqueEtudiantKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setVoitureThermiqueEtudiantKm(Integer voitureThermiqueEtudiantKm) {
        this.voitureThermiqueEtudiantKm = voitureThermiqueEtudiantKm;
    }

    public Integer getVoitureElectriqueEtudiantKm() {
        return voitureElectriqueEtudiantKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setVoitureElectriqueEtudiantKm(Integer voitureElectriqueEtudiantKm) {
        this.voitureElectriqueEtudiantKm = voitureElectriqueEtudiantKm;
    }

    public Integer getVoitureHybrideEtudiantKm() {
        return voitureHybrideEtudiantKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setVoitureHybrideEtudiantKm(Integer voitureHybrideEtudiantKm) {
        this.voitureHybrideEtudiantKm = voitureHybrideEtudiantKm;
    }

    public Integer getMotoEtudiantKm() {
        return motoEtudiantKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setMotoEtudiantKm(Integer motoEtudiantKm) {
        this.motoEtudiantKm = motoEtudiantKm;
    }

    public Integer getTrainRegionalEtudiantKm() {
        return trainRegionalEtudiantKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setTrainRegionalEtudiantKm(Integer trainRegionalEtudiantKm) {
        this.trainRegionalEtudiantKm = trainRegionalEtudiantKm;
    }

    public Integer getBusEtudiantKm() {
        return busEtudiantKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setBusEtudiantKm(Integer busEtudiantKm) {
        this.busEtudiantKm = busEtudiantKm;
    }

    public Integer getMetroTramwayEtudiantKm() {
        return metroTramwayEtudiantKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setMetroTramwayEtudiantKm(Integer metroTramwayEtudiantKm) {
        this.metroTramwayEtudiantKm = metroTramwayEtudiantKm;
    }

    public Integer getVeloEtudiantKm() {
        return veloEtudiantKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setVeloEtudiantKm(Integer veloEtudiantKm) {
        this.veloEtudiantKm = veloEtudiantKm;
    }

    public Integer getTrottinetteElectriqueEtudiantKm() {
        return trottinetteElectriqueEtudiantKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setTrottinetteElectriqueEtudiantKm(Integer trottinetteElectriqueEtudiantKm) {
        this.trottinetteElectriqueEtudiantKm = trottinetteElectriqueEtudiantKm;
    }

    public Integer getVeloElectriqueEtudiantKm() {
        return veloElectriqueEtudiantKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setVeloElectriqueEtudiantKm(Integer veloElectriqueEtudiantKm) {
        this.veloElectriqueEtudiantKm = veloElectriqueEtudiantKm;
    }

    public Integer getMarcheAPiedEtudiantKm() {
        return marcheAPiedEtudiantKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setMarcheAPiedEtudiantKm(Integer marcheAPiedEtudiantKm) {
        this.marcheAPiedEtudiantKm = marcheAPiedEtudiantKm;
    }

    public Integer getNbJoursDeplacementEtudiant() {
        return nbJoursDeplacementEtudiant;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setNbJoursDeplacementEtudiant(Integer nbJoursDeplacementEtudiant) {
        this.nbJoursDeplacementEtudiant = nbJoursDeplacementEtudiant;
    }

    public Integer getVoitureThermiqueSalarieKm() {
        return voitureThermiqueSalarieKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setVoitureThermiqueSalarieKm(Integer voitureThermiqueSalarieKm) {
        this.voitureThermiqueSalarieKm = voitureThermiqueSalarieKm;
    }

    public Integer getVoitureElectriqueSalarieKm() {
        return voitureElectriqueSalarieKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setVoitureElectriqueSalarieKm(Integer voitureElectriqueSalarieKm) {
        this.voitureElectriqueSalarieKm = voitureElectriqueSalarieKm;
    }

    public Integer getVoitureHybrideSalarieKm() {
        return voitureHybrideSalarieKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setVoitureHybrideSalarieKm(Integer voitureHybrideSalarieKm) {
        this.voitureHybrideSalarieKm = voitureHybrideSalarieKm;
    }

    public Integer getMotoSalarieKm() {
        return motoSalarieKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setMotoSalarieKm(Integer motoSalarieKm) {
        this.motoSalarieKm = motoSalarieKm;
    }

    public Integer getTrainRegionalSalarieKm() {
        return trainRegionalSalarieKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setTrainRegionalSalarieKm(Integer trainRegionalSalarieKm) {
        this.trainRegionalSalarieKm = trainRegionalSalarieKm;
    }

    public Integer getBusSalarieKm() {
        return busSalarieKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setBusSalarieKm(Integer busSalarieKm) {
        this.busSalarieKm = busSalarieKm;
    }

    public Integer getMetroTramwaySalarieKm() {
        return metroTramwaySalarieKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setMetroTramwaySalarieKm(Integer metroTramwaySalarieKm) {
        this.metroTramwaySalarieKm = metroTramwaySalarieKm;
    }

    public Integer getVeloSalarieKm() {
        return veloSalarieKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setVeloSalarieKm(Integer veloSalarieKm) {
        this.veloSalarieKm = veloSalarieKm;
    }

    public Integer getTrottinetteElectriqueSalarieKm() {
        return trottinetteElectriqueSalarieKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setTrottinetteElectriqueSalarieKm(Integer trottinetteElectriqueSalarieKm) {
        this.trottinetteElectriqueSalarieKm = trottinetteElectriqueSalarieKm;
    }

    public Integer getVeloElectriqueSalarieKm() {
        return veloElectriqueSalarieKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setVeloElectriqueSalarieKm(Integer veloElectriqueSalarieKm) {
        this.veloElectriqueSalarieKm = veloElectriqueSalarieKm;
    }

    public Integer getMarcheAPiedSalarieKm() {
        return marcheAPiedSalarieKm;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setMarcheAPiedSalarieKm(Integer marcheAPiedSalarieKm) {
        this.marcheAPiedSalarieKm = marcheAPiedSalarieKm;
    }

    public Integer getNbJoursDeplacementSalarie() {
        return nbJoursDeplacementSalarie;
    }

    @com.fasterxml.jackson.annotation.JsonSetter(nulls = com.fasterxml.jackson.annotation.Nulls.AS_EMPTY)

    public void setNbJoursDeplacementSalarie(Integer nbJoursDeplacementSalarie) {
        this.nbJoursDeplacementSalarie = nbJoursDeplacementSalarie;
    }
}
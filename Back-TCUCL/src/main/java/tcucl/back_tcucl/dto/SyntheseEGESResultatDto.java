package tcucl.back_tcucl.dto;

public class SyntheseEGESResultatDto {
    // Les nombres restent des sous-totaux calculables, jamais un bilan certifié en présence d'avertissements.
    private final java.util.Set<String> avertissementsCalcul = new java.util.LinkedHashSet<>();

    public java.util.Set<String> getAvertissementsCalcul() {
        return java.util.Collections.unmodifiableSet(avertissementsCalcul);
    }

    public boolean isCalculComplet() {
        return avertissementsCalcul.isEmpty();
    }

    public void ajouterAvertissementCalcul(String message) {
        avertissementsCalcul.add(message);
    }

    private Float emissionFugitivesGlobal;
    private Float emissionFugitivesParUsager;

    private Float energieGlobal;
    private Float energieParUsager;
    private Float mobiliteDomicileTravailGlobal;
    private Float mobiliteDomicileTravailParUsager;
    private Float autreMobiliteFrGlobal;
    private Float autreMobiliteFrParUsager;
    private Float mobiliteInternationalGlobal;
    private Float mobiliteInternationalParUsager;
    private Float batimentParkingGlobal;
    private Float batimentParkingParUsager;
    private Float numeriqueGlobal;
    private Float numeriqueParUsager;
    private Float autreImmobilisationGlobal;
    private Float autreImmobilisationParUsager;
    private Float achatGlobal;
    private Float achatParUsager;
    private Float dechetGlobal;
    private Float dechetParUsager;
    private Float bilanCarboneTotalGlobal;
    private Float bilanCarboneTotalParUsager;
    private Float emissionEvitee;


    private Float emissionDirecteCombustion;
    private Float emissionDirecteMoteurThermique;
    private Float emissionDirecteFugitives;
    private Float emissionIndirecteConsoElec;
    private Float emissionIndirecteConsoVapeurChaleurFroid;
    private Float emissionNonIncluseDansDirectOuIndirecte;
    private Float achatProduitOuService;
    private Float immobilisationBien;
    private Float dechet;
    private Float deplacementProfessionnel;
    private Float deplacementDomicileTravail;
    private Float bilanCarboneTotalScope;
    private Integer effectifTotal;
    private Float surfaceTotaleBatiments;
    private Float consoEnergieFinaleParM2;
    private Float consoEnergiePrimaireParM2;
    private Float intensiteCarboneParM2;
    private Float bilanCarboneTotalParM2;

    public SyntheseEGESResultatDto() {
    }

    public Float getEmissionFugitivesGlobal() {
        return emissionFugitivesGlobal;
    }

    public void setEmissionFugitivesGlobal(Float emissionFugitivesGlobal) {
        this.emissionFugitivesGlobal = emissionFugitivesGlobal;
    }

    public Float getEmissionFugitivesParUsager() {
        return emissionFugitivesParUsager;
    }

    public void setEmissionFugitivesParUsager(Float emissionFugitivesParUsager) {
        this.emissionFugitivesParUsager = emissionFugitivesParUsager;
    }

    public Float getEnergieGlobal() {
        return energieGlobal;
    }

    public void setEnergieGlobal(Float energieGlobal) {
        this.energieGlobal = energieGlobal;
    }

    public Float getEnergieParUsager() {
        return energieParUsager;
    }

    public void setEnergieParUsager(Float energieParUsager) {
        this.energieParUsager = energieParUsager;
    }

    public Float getMobiliteDomicileTravailGlobal() {
        return mobiliteDomicileTravailGlobal;
    }

    public void setMobiliteDomicileTravailGlobal(Float mobiliteDomicileTravailGlobal) {
        this.mobiliteDomicileTravailGlobal = mobiliteDomicileTravailGlobal;
    }

    public Float getMobiliteDomicileTravailParUsager() {
        return mobiliteDomicileTravailParUsager;
    }

    public void setMobiliteDomicileTravailParUsager(Float mobiliteDomicileTravailParUsager) {
        this.mobiliteDomicileTravailParUsager = mobiliteDomicileTravailParUsager;
    }

    public Float getAutreMobiliteFrGlobal() {
        return autreMobiliteFrGlobal;
    }

    public void setAutreMobiliteFrGlobal(Float autreMobiliteFrGlobal) {
        this.autreMobiliteFrGlobal = autreMobiliteFrGlobal;
    }

    public Float getAutreMobiliteFrParUsager() {
        return autreMobiliteFrParUsager;
    }

    public void setAutreMobiliteFrParUsager(Float autreMobiliteFrParUsager) {
        this.autreMobiliteFrParUsager = autreMobiliteFrParUsager;
    }

    public Float getMobiliteInternationalGlobal() {
        return mobiliteInternationalGlobal;
    }

    public void setMobiliteInternationalGlobal(Float mobiliteInternationalGlobal) {
        this.mobiliteInternationalGlobal = mobiliteInternationalGlobal;
    }

    public Float getMobiliteInternationalParUsager() {
        return mobiliteInternationalParUsager;
    }

    public void setMobiliteInternationalParUsager(Float mobiliteInternationalParUsager) {
        this.mobiliteInternationalParUsager = mobiliteInternationalParUsager;
    }

    public Float getBatimentParkingGlobal() {
        return batimentParkingGlobal;
    }

    public void setBatimentParkingGlobal(Float batimentParkingGlobal) {
        this.batimentParkingGlobal = batimentParkingGlobal;
    }

    public Float getBatimentParkingParUsager() {
        return batimentParkingParUsager;
    }

    public void setBatimentParkingParUsager(Float batimentParkingParUsager) {
        this.batimentParkingParUsager = batimentParkingParUsager;
    }

    public Float getNumeriqueGlobal() {
        return numeriqueGlobal;
    }

    public void setNumeriqueGlobal(Float numeriqueGlobal) {
        this.numeriqueGlobal = numeriqueGlobal;
    }

    public Float getNumeriqueParUsager() {
        return numeriqueParUsager;
    }

    public void setNumeriqueParUsager(Float numeriqueParUsager) {
        this.numeriqueParUsager = numeriqueParUsager;
    }

    public Float getAutreImmobilisationGlobal() {
        return autreImmobilisationGlobal;
    }

    public void setAutreImmobilisationGlobal(Float autreImmobilisationGlobal) {
        this.autreImmobilisationGlobal = autreImmobilisationGlobal;
    }

    public Float getAutreImmobilisationParUsager() {
        return autreImmobilisationParUsager;
    }

    public void setAutreImmobilisationParUsager(Float autreImmobilisationParUsager) {
        this.autreImmobilisationParUsager = autreImmobilisationParUsager;
    }

    public Float getAchatGlobal() {
        return achatGlobal;
    }

    public void setAchatGlobal(Float achatGlobal) {
        this.achatGlobal = achatGlobal;
    }

    public Float getAchatParUsager() {
        return achatParUsager;
    }

    public void setAchatParUsager(Float achatParUsager) {
        this.achatParUsager = achatParUsager;
    }

    public Float getDechetGlobal() {
        return dechetGlobal;
    }

    public void setDechetGlobal(Float dechetGlobal) {
        this.dechetGlobal = dechetGlobal;
    }

    public Float getDechetParUsager() {
        return dechetParUsager;
    }

    public void setDechetParUsager(Float dechetParUsager) {
        this.dechetParUsager = dechetParUsager;
    }

    public Float getBilanCarboneTotalGlobal() {
        return bilanCarboneTotalGlobal;
    }

    public void setBilanCarboneTotalGlobal(Float bilanCarboneTotalGlobal) {
        this.bilanCarboneTotalGlobal = bilanCarboneTotalGlobal;
    }

    public Float getBilanCarboneTotalParUsager() {
        return bilanCarboneTotalParUsager;
    }

    public void setBilanCarboneTotalParUsager(Float bilanCarboneTotalParUsager) {
        this.bilanCarboneTotalParUsager = bilanCarboneTotalParUsager;
    }

    public Float getEmissionEvitee() {
        return emissionEvitee;
    }

    public void setEmissionEvitee(Float emissionEvitee) {
        this.emissionEvitee = emissionEvitee;
    }

    public Float getEmissionDirecteCombustion() {
        return emissionDirecteCombustion;
    }

    public void setEmissionDirecteCombustion(Float emissionDirecteCombustion) {
        this.emissionDirecteCombustion = emissionDirecteCombustion;
    }

    public Float getEmissionDirecteMoteurThermique() {
        return emissionDirecteMoteurThermique;
    }

    public void setEmissionDirecteMoteurThermique(Float emissionDirecteMoteurThermique) {
        this.emissionDirecteMoteurThermique = emissionDirecteMoteurThermique;
    }

    public Float getEmissionDirecteFugitives() {
        return emissionDirecteFugitives;
    }

    public void setEmissionDirecteFugitives(Float emissionDirecteFugitives) {
        this.emissionDirecteFugitives = emissionDirecteFugitives;
    }

    public Float getEmissionIndirecteConsoElec() {
        return emissionIndirecteConsoElec;
    }

    public void setEmissionIndirecteConsoElec(Float emissionIndirecteConsoElec) {
        this.emissionIndirecteConsoElec = emissionIndirecteConsoElec;
    }

    public Float getEmissionIndirecteConsoVapeurChaleurFroid() {
        return emissionIndirecteConsoVapeurChaleurFroid;
    }

    public void setEmissionIndirecteConsoVapeurChaleurFroid(Float emissionIndirecteConsoVapeurChaleurFroid) {
        this.emissionIndirecteConsoVapeurChaleurFroid = emissionIndirecteConsoVapeurChaleurFroid;
    }

    public Float getEmissionNonIncluseDansDirectOuIndirecte() {
        return emissionNonIncluseDansDirectOuIndirecte;
    }

    public void setEmissionNonIncluseDansDirectOuIndirecte(Float emissionNonIncluseDansDirectOuIndirecte) {
        this.emissionNonIncluseDansDirectOuIndirecte = emissionNonIncluseDansDirectOuIndirecte;
    }

    public Float getAchatProduitOuService() {
        return achatProduitOuService;
    }

    public void setAchatProduitOuService(Float achatProduitOuService) {
        this.achatProduitOuService = achatProduitOuService;
    }

    public Float getImmobilisationBien() {
        return immobilisationBien;
    }

    public void setImmobilisationBien(Float immobilisationBien) {
        this.immobilisationBien = immobilisationBien;
    }

    public Float getDechet() {
        return dechet;
    }

    public void setDechet(Float dechet) {
        this.dechet = dechet;
    }

    public Float getDeplacementProfessionnel() {
        return deplacementProfessionnel;
    }

    public void setDeplacementProfessionnel(Float deplacementProfessionnel) {
        this.deplacementProfessionnel = deplacementProfessionnel;
    }

    public Float getDeplacementDomicileTravail() {
        return deplacementDomicileTravail;
    }

    public void setDeplacementDomicileTravail(Float deplacementDomicileTravail) {
        this.deplacementDomicileTravail = deplacementDomicileTravail;
    }

    public Float getBilanCarboneTotalScope() {
        return bilanCarboneTotalScope;
    }

    public void setBilanCarboneTotalScope(Float bilanCarboneTotalScope) {
        this.bilanCarboneTotalScope = bilanCarboneTotalScope;
    }

    public Integer getEffectifTotal() {
        return effectifTotal;
    }

    public void setEffectifTotal(Integer effectifTotal) {
        this.effectifTotal = effectifTotal;
    }

    public Float getSurfaceTotaleBatiments() {
        return surfaceTotaleBatiments;
    }

    public void setSurfaceTotaleBatiments(Float surfaceTotaleBatiments) {
        this.surfaceTotaleBatiments = surfaceTotaleBatiments;
    }

    public Float getConsoEnergieFinaleParM2() {
        return consoEnergieFinaleParM2;
    }

    public void setConsoEnergieFinaleParM2(Float consoEnergieFinaleParM2) {
        this.consoEnergieFinaleParM2 = consoEnergieFinaleParM2;
    }

    public Float getConsoEnergiePrimaireParM2() {
        return consoEnergiePrimaireParM2;
    }

    public void setConsoEnergiePrimaireParM2(Float consoEnergiePrimaireParM2) {
        this.consoEnergiePrimaireParM2 = consoEnergiePrimaireParM2;
    }

    public Float getIntensiteCarboneParM2() {
        return intensiteCarboneParM2;
    }

    public void setIntensiteCarboneParM2(Float intensiteCarboneParM2) {
        this.intensiteCarboneParM2 = intensiteCarboneParM2;
    }

    public Float getBilanCarboneTotalParM2() {
        return bilanCarboneTotalParM2;
    }

    public void setBilanCarboneTotalParM2(Float bilanCarboneTotalParM2) {
        this.bilanCarboneTotalParM2 = bilanCarboneTotalParM2;
    }
}

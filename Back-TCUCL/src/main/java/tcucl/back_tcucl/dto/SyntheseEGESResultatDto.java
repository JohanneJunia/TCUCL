package tcucl.back_tcucl.dto;

public class SyntheseEGESResultatDto {
    // Les nombres restent des sous-totaux calculables, jamais un bilan certifié en présence d'avertissements.
    public record FacteurManquant(int annee,String categorie,String type,String unite) {}
    private final java.util.Set<FacteurManquant> facteursManquants = new java.util.LinkedHashSet<>();
    public java.util.Set<FacteurManquant> getFacteursManquants() { return java.util.Collections.unmodifiableSet(facteursManquants); }
    public void ajouterFacteurManquant(FacteurManquant facteur) { facteursManquants.add(facteur); }
    /** Poste de rattachement d'un avertissement émis hors d'un poste de calcul identifié. */
    public static final String HORS_POSTE = "";
    // Message affiché -> poste qui l'a émis. Le poste n'est jamais déduit du texte du message.
    private final java.util.Map<String, String> avertissementsCalcul = new java.util.LinkedHashMap<>();

    public java.util.Set<String> getAvertissementsCalcul() {
        return java.util.Collections.unmodifiableSet(avertissementsCalcul.keySet());
    }

    /** Postes ayant émis au moins un avertissement ({@link #HORS_POSTE} pour un avertissement général). */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public java.util.Set<String> getPostesAvertis() {
        return java.util.Set.copyOf(avertissementsCalcul.values());
    }

    public boolean isCalculComplet() {
        return avertissementsCalcul.isEmpty();
    }

    /** Avertissement général, non rattaché à un poste : il rend tous les postes non vérifiables. */
    public void ajouterAvertissementCalcul(String message) {
        avertissementsCalcul.putIfAbsent(message, HORS_POSTE);
    }

    /** Avertissement rattaché à un poste ; le message affiché est préfixé par le libellé du poste. */
    public void ajouterAvertissementPoste(String poste, String message) {
        avertissementsCalcul.putIfAbsent(poste + " : " + message, poste == null ? HORS_POSTE : poste);
    }

    public void retirerAvertissementEcartScopesHistorique() {
        avertissementsCalcul.keySet().removeIf(a -> a.startsWith("Bilan historique : écart secteur/scopes de "));
    }
    private String noteReconciliationScopes;
    public String getNoteReconciliationScopes() { return noteReconciliationScopes; }
    public void setNoteReconciliationScopes(String note) { this.noteReconciliationScopes = note; }

    // Les limites méthodologiques ne sont pas des contributions manquantes par secteur.
    // Projection indicative : la référence Excel et les champs réglementaires restent intacts.
    private Float dechetScopeAjuste;
    private Float totalScopeAjuste;
    public Float getDechetScopeAjuste() { return dechetScopeAjuste; }
    public void setDechetScopeAjuste(Float valeur) { dechetScopeAjuste = valeur; }
    public Float getTotalScopeAjuste() { return totalScopeAjuste; }
    public void setTotalScopeAjuste(Float valeur) { totalScopeAjuste = valeur; }
    private String sourceBilan;
    private String dateValidationReconciliation;
    private SyntheseEGESResultatDto referenceHistorique;
    private final java.util.Set<String> limitesBilan = new java.util.LinkedHashSet<>();
    public String getSourceBilan() { return sourceBilan != null ? sourceBilan : (bilanHistorique ? "ARCHIVE" : "RECALCUL"); }
    public void setSourceBilan(String source) { sourceBilan = source; }
    public String getDateValidationReconciliation() { return dateValidationReconciliation; }
    public void setDateValidationReconciliation(String date) { dateValidationReconciliation = date; }
    public SyntheseEGESResultatDto getReferenceHistorique() { return referenceHistorique; }
    public void setReferenceHistorique(SyntheseEGESResultatDto reference) { referenceHistorique = reference; }
    public java.util.Set<String> getLimitesBilan() { return java.util.Collections.unmodifiableSet(limitesBilan); }
    public void ajouterLimiteBilan(String limite) { limitesBilan.add(limite); }
    public boolean isBilanReconcilie() { return "RECONCILIE".equals(getSourceBilan()); }

    /** Ventilation par scope d'un bilan réconcilié par secteur, ajustée aux secteurs recalculés (indicative). */
    private SyntheseEGESResultatDto scopesAjustes;
    public SyntheseEGESResultatDto getScopesAjustes() { return scopesAjustes; }
    public void setScopesAjustes(SyntheseEGESResultatDto scopes) { scopesAjustes = scopes; }

    /** Contribution de chaque secteur (identifiant) à chaque poste de scope (nom du champ), calculée avec les scopes. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    private java.util.Map<String, java.util.Map<String, Float>> ventilationParSecteur = new java.util.LinkedHashMap<>();
    @com.fasterxml.jackson.annotation.JsonIgnore
    public java.util.Map<String, java.util.Map<String, Float>> getVentilationParSecteur() { return ventilationParSecteur; }
    public void ventiler(String secteur, String champ, Float valeur) {
        if (valeur == null || !Float.isFinite(valeur) || valeur == 0f) return;
        ventilationParSecteur.computeIfAbsent(secteur, k -> new java.util.LinkedHashMap<>()).merge(champ, valeur, Float::sum);
    }

    /** Copie des seuls champs de scope (postes, total, émissions évitées). */
    public SyntheseEGESResultatDto copieScopes() {
        var c = new SyntheseEGESResultatDto();
        c.setBilanHistorique(isBilanHistorique());
        c.emissionDirecteCombustion = emissionDirecteCombustion; c.emissionDirecteMoteurThermique = emissionDirecteMoteurThermique;
        c.emissionDirecteHorsEnergie = emissionDirecteHorsEnergie; c.emissionDirecteFugitives = emissionDirecteFugitives;
        c.emissionBiomasse = emissionBiomasse; c.emissionIndirecteConsoElec = emissionIndirecteConsoElec;
        c.emissionIndirecteConsoVapeurChaleurFroid = emissionIndirecteConsoVapeurChaleurFroid;
        c.emissionNonIncluseDansDirectOuIndirecte = emissionNonIncluseDansDirectOuIndirecte;
        c.achatProduitOuService = achatProduitOuService; c.immobilisationBien = immobilisationBien; c.dechet = dechet;
        c.transportMarchandiseAmont = transportMarchandiseAmont; c.deplacementProfessionnel = deplacementProfessionnel;
        c.leasingAmont = leasingAmont; c.investissement = investissement; c.transportVisiteursClients = transportVisiteursClients;
        c.transportMarchandiseAval = transportMarchandiseAval; c.utilisationProduitVendu = utilisationProduitVendu;
        c.finVieProduitVendu = finVieProduitVendu; c.franchiseAval = franchiseAval; c.leasingAval = leasingAval;
        c.deplacementDomicileTravail = deplacementDomicileTravail; c.autreEmissionIndirecte = autreEmissionIndirecte;
        c.bilanCarboneTotalScope = bilanCarboneTotalScope; c.emissionEvitee = emissionEvitee;
        return c;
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


    private boolean bilanHistorique;
    public boolean isBilanHistorique() { return bilanHistorique; }
    public void setBilanHistorique(boolean bilanHistorique) { this.bilanHistorique = bilanHistorique; }

    private Float emissionDirecteHorsEnergie;
    public Float getEmissionDirecteHorsEnergie() { return emissionDirecteHorsEnergie; }
    public void setEmissionDirecteHorsEnergie(Float valeur) { this.emissionDirecteHorsEnergie = valeur; }
    private Float emissionBiomasse;
    public Float getEmissionBiomasse() { return emissionBiomasse; }
    public void setEmissionBiomasse(Float valeur) { this.emissionBiomasse = valeur; }
    private Float transportMarchandiseAmont;
    public Float getTransportMarchandiseAmont() { return transportMarchandiseAmont; }
    public void setTransportMarchandiseAmont(Float valeur) { this.transportMarchandiseAmont = valeur; }
    private Float leasingAmont;
    public Float getLeasingAmont() { return leasingAmont; }
    public void setLeasingAmont(Float valeur) { this.leasingAmont = valeur; }
    private Float investissement;
    public Float getInvestissement() { return investissement; }
    public void setInvestissement(Float valeur) { this.investissement = valeur; }
    private Float transportVisiteursClients;
    public Float getTransportVisiteursClients() { return transportVisiteursClients; }
    public void setTransportVisiteursClients(Float valeur) { this.transportVisiteursClients = valeur; }
    private Float transportMarchandiseAval;
    public Float getTransportMarchandiseAval() { return transportMarchandiseAval; }
    public void setTransportMarchandiseAval(Float valeur) { this.transportMarchandiseAval = valeur; }
    private Float utilisationProduitVendu;
    public Float getUtilisationProduitVendu() { return utilisationProduitVendu; }
    public void setUtilisationProduitVendu(Float valeur) { this.utilisationProduitVendu = valeur; }
    private Float finVieProduitVendu;
    public Float getFinVieProduitVendu() { return finVieProduitVendu; }
    public void setFinVieProduitVendu(Float valeur) { this.finVieProduitVendu = valeur; }
    private Float franchiseAval;
    public Float getFranchiseAval() { return franchiseAval; }
    public void setFranchiseAval(Float valeur) { this.franchiseAval = valeur; }
    private Float leasingAval;
    public Float getLeasingAval() { return leasingAval; }
    public void setLeasingAval(Float valeur) { this.leasingAval = valeur; }
    private Float autreEmissionIndirecte;
    public Float getAutreEmissionIndirecte() { return autreEmissionIndirecte; }
    public void setAutreEmissionIndirecte(Float valeur) { this.autreEmissionIndirecte = valeur; }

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

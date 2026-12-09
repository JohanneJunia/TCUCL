package tcucl.back_tcucl.service.impl;

import org.springframework.stereotype.Service;
import tcucl.back_tcucl.dto.ListIdDto;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;
import tcucl.back_tcucl.entity.onglet.GeneralOnglet;
import tcucl.back_tcucl.entity.onglet.batiment.BatimentExistantOuNeufConstruit;
import tcucl.back_tcucl.entity.onglet.energie.enums.EnumEnergie_UniteBois;
import tcucl.back_tcucl.entity.onglet.energie.enums.EnumEnergie_UniteFioul;
import tcucl.back_tcucl.service.*;
import jakarta.persistence.EntityNotFoundException;
import java.util.Objects;

@Service
public class SyntheseEGESServiceImpl implements SyntheseEGESService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(SyntheseEGESServiceImpl.class);


    private final AnneeService anneeService;
    private final EntiteService entiteService;
    private final GeneralOngletService generalOngletService;
    private final EnergieOngletService energieOngletService;
    private final AchatOngletService achatOngletService;
    private final AutreImmobilisationOngletService autreImmobilisationOngletService;
    private final AutreMobFrOngletService autreMobFrOngletService;
    private final BatimentImmobilisationMobilierOngletService batimentImmobilisationMobilierOngletService;
    private final DechetOngletService dechetOngletService;
    private final EmissionFugitiveOngletService emissionFugitiveOngletService;
    private final MobiliteDomicileTravailOngletService mobiliteDomicileTravailOngletService;
    private final MobInternationalOngletService mobInternationalOngletService;
    private final NumeriqueOngletService numeriqueOngletService;
    private final ParkingVoirieOngletService parkingVoirieOngletService;
    private final VehiculeOngletService vehiculeOngletService;

    public SyntheseEGESServiceImpl(AnneeService anneeService,
                                   EntiteService entiteService,
                                   GeneralOngletService generalOngletService,
                                   EnergieOngletService energieOngletService,
                                   AchatOngletService achatOngletService,
                                   AutreImmobilisationOngletService autreImmobilisationOngletService,
                                   AutreMobFrOngletService autreMobFrOngletService,
                                   BatimentImmobilisationMobilierOngletService batimentImmobilisationMobilierOngletService,
                                   DechetOngletService dechetOngletService,
                                   EmissionFugitiveOngletService emissionFugitiveOngletService,
                                   MobiliteDomicileTravailOngletService mobiliteDomicileTravailOngletService,
                                   MobInternationalOngletService mobInternationalOngletService,
                                   NumeriqueOngletService numeriqueOngletService,
                                   ParkingVoirieOngletService parkingVoirieOngletService,
                                   VehiculeOngletService vehiculeOngletService) {
        this.anneeService = anneeService;
        this.entiteService = entiteService;
        this.generalOngletService = generalOngletService;
        this.energieOngletService = energieOngletService;
        this.achatOngletService = achatOngletService;
        this.autreImmobilisationOngletService = autreImmobilisationOngletService;
        this.autreMobFrOngletService = autreMobFrOngletService;
        this.batimentImmobilisationMobilierOngletService = batimentImmobilisationMobilierOngletService;
        this.dechetOngletService = dechetOngletService;
        this.emissionFugitiveOngletService = emissionFugitiveOngletService;
        this.mobiliteDomicileTravailOngletService = mobiliteDomicileTravailOngletService;
        this.mobInternationalOngletService = mobInternationalOngletService;
        this.numeriqueOngletService = numeriqueOngletService;
        this.parkingVoirieOngletService = parkingVoirieOngletService;
        this.vehiculeOngletService = vehiculeOngletService;
    }

    @Override
    public SyntheseEGESResultatDto getSyntheseEGESResultat(Long entiteId, Integer annee) {
        ListIdDto onglets = null;
        try {
            onglets = anneeService.getongletIdListForEntiteAndAnnee(entiteId, annee);
        } catch (EntityNotFoundException e) {
            var absent = new SyntheseEGESResultatDto();
            absent.ajouterAvertissementCalcul("Aucune année de saisie disponible.");
            return absent;
        }

        SyntheseEGESResultatDto syntheseEGESResultatDto = new SyntheseEGESResultatDto();

        try (var diagnostic = new DiagnosticCalculEGES(syntheseEGESResultatDto)) {
            calculer(onglets, syntheseEGESResultatDto);
        }
        return syntheseEGESResultatDto;
    }

    private void calculer(ListIdDto onglets, SyntheseEGESResultatDto syntheseEGESResultatDto) {
        // 1. Gestion des usagers
        DiagnosticCalculEGES.poste("Général");
        int nbEtudiant = 0;
        int nbSalarie = 0;
        Long generalOngletId = onglets != null ? onglets.getGeneralOnglet() : null;
        if (generalOngletId == null) DiagnosticCalculEGES.signaler("Onglet Général absent.");
        if (generalOngletId != null) {
            GeneralOnglet generalData = lire(() -> generalOngletService.getGeneralOngletById(generalOngletId));
            if (generalData != null) {
                if (generalData.getNbEtudiant() != null) nbEtudiant = generalData.getNbEtudiant();
                if (generalData.getNbSalarie() != null) nbSalarie = generalData.getNbSalarie();
            }
        }
        int totalUsagers = nbEtudiant + nbSalarie;
        syntheseEGESResultatDto.setEffectifTotal(totalUsagers);

        // 2. Émissions fugitives
        DiagnosticCalculEGES.poste("Émissions fugitives");
        Long emissionFugitiveOngletId = onglets != null ? onglets.getEmissionFugitiveOnglet() : null;
        if (emissionFugitiveOngletId == null) DiagnosticCalculEGES.signaler("Onglet Émissions fugitives absent.");
        Float emissionFugitivesGlobal = 0.0f;
        if (emissionFugitiveOngletId != null) {
            var res = lire(() -> emissionFugitiveOngletService.getEmissionFugitiveResult(emissionFugitiveOngletId));
            if (res != null) {
                emissionFugitivesGlobal = sousTotal(res.getTotalEmissionGES());
            }
        }
        syntheseEGESResultatDto.setEmissionFugitivesGlobal(emissionFugitivesGlobal);
        syntheseEGESResultatDto.setEmissionFugitivesParUsager(calculerParUsager(emissionFugitivesGlobal, totalUsagers));

        // 3. Énergie
        DiagnosticCalculEGES.poste("Énergie");
        Long energieOngletId = onglets != null ? onglets.getEnergieOnglet() : null;
        if (energieOngletId == null) DiagnosticCalculEGES.signaler("Onglet Énergie absent.");
        Float energieGlobal = 0.0f;
        Float surfaceTotaleBatiments = 0.0f;
        Float consoEnergieFinaleParM2 = 0.0f;
        Float consoEnergiePrimaireParM2 = 0.0f;
        Float intensiteCarboneParM2 = 0.0f;
        var resultatEnergie = energieOngletId == null ? null :
                lire(() -> energieOngletService.getEnergieResultat(energieOngletId));
        if (energieOngletId != null) {
            var res = resultatEnergie;
            if (res != null) {
                energieGlobal = sousTotal(res.getTotalPosteFluides());
                surfaceTotaleBatiments = safeFloat(res.getSurfaceTotaleBatiments());
                consoEnergieFinaleParM2 = safeFloat(res.getConsoEnergieFinaleParM2());
                consoEnergiePrimaireParM2 = safeFloat(res.getConsoEnergiePrimaireParM2());
                intensiteCarboneParM2 = safeFloat(res.getIntensiteCarboneParM2());
            }
        }
        syntheseEGESResultatDto.setEnergieGlobal(energieGlobal);
        syntheseEGESResultatDto.setEnergieParUsager(calculerParUsager(energieGlobal, totalUsagers));

        // 4. Mobilité domicile-travail
        DiagnosticCalculEGES.poste("Mobilité domicile-travail");
        Long mobiliteDomicileTravailOngletId = onglets != null ? onglets.getMobiliteDomicileTravailOnglet() : null;
        if (mobiliteDomicileTravailOngletId == null) DiagnosticCalculEGES.signaler("Onglet Mobilité domicile-travail absent.");
        Float mobiliteDomicileTravailGlobal = 0.0f;
        if (mobiliteDomicileTravailOngletId != null) {
            var res = lire(() -> mobiliteDomicileTravailOngletService.getMobiliteDomicileTravailResultat(mobiliteDomicileTravailOngletId));
            if (res != null) {
                mobiliteDomicileTravailGlobal = sousTotal(res.getTotalPosteMobiliteFrance());
            }
        }
        syntheseEGESResultatDto.setMobiliteDomicileTravailGlobal(mobiliteDomicileTravailGlobal);
        syntheseEGESResultatDto.setMobiliteDomicileTravailParUsager(calculerParUsager(mobiliteDomicileTravailGlobal, totalUsagers));

        // 5. Autre mobilité France (inclut Véhicules)
        DiagnosticCalculEGES.poste("Autres déplacements France");
        Long autreMobFrOngletId = onglets != null ? onglets.getAutreMobFrOnglet() : null;
        if (autreMobFrOngletId == null) DiagnosticCalculEGES.signaler("Onglet Autres déplacements France absent.");
        Long vehiculeOngletId = onglets != null ? onglets.getVehiculeOnglet() : null;
        if (vehiculeOngletId == null) DiagnosticCalculEGES.signaler("Onglet Véhicules absent.");
        Float autreMobFrTotal = 0.0f;
        if (autreMobFrOngletId != null) {
            var res = lire(() -> autreMobFrOngletService.getAutreMobFrResultat(autreMobFrOngletId));
            if (res != null) autreMobFrTotal = sousTotal(res.getTotalPosteMobiliteFrance());
        }

        Float vehiculeTotal = 0.0f;
        Float totalEmissionGESPetrole = 0.0f;
        Float totalEmissionGESElectrique = 0.0f;
        Float totalEmissionGESFabrication = 0.0f;
        if (vehiculeOngletId != null) {
            var res = lire(() -> vehiculeOngletService.getVehiculeResult(vehiculeOngletId));
            if (res != null) {
                vehiculeTotal = sousTotal(res.getTotalEmissionGES());
                totalEmissionGESPetrole = safeFloat(res.getTotalEmissionGESPetrole());
                totalEmissionGESElectrique = safeFloat(res.getTotalEmissionGESElectrique());
                totalEmissionGESFabrication = safeFloat(res.getTotalEmissionGESFabrication());
            }
        }

        Float autreMobiliteFrGlobal = autreMobFrTotal + vehiculeTotal;
        autreMobiliteFrGlobal = safeFloat(autreMobiliteFrGlobal);
        syntheseEGESResultatDto.setAutreMobiliteFrGlobal(autreMobiliteFrGlobal);
        syntheseEGESResultatDto.setAutreMobiliteFrParUsager(calculerParUsager(autreMobiliteFrGlobal, totalUsagers));

        // 6. Mobilité internationale
        DiagnosticCalculEGES.poste("Mobilité internationale");
        Long mobInternationalOngletId = onglets != null ? onglets.getMobInternationalOnglet() : null;
        if (mobInternationalOngletId == null) DiagnosticCalculEGES.signaler("Onglet Mobilité internationale absent.");
        Float mobiliteInternationalGlobal = 0.0f;
        if (mobInternationalOngletId != null) {
            var res = lire(() -> mobInternationalOngletService.getMobInternationalResultat(mobInternationalOngletId));
            if (res != null) {
                Float proEu = safeFloat(res.getEmissionGesProEurope());
                Float stageEu = safeFloat(res.getEmissionGesStageEurope());
                Float semEu = safeFloat(res.getEmissionGesSemestresEtudiantsEurope());
                Float proHorsEu = safeFloat(res.getEmissionGesProHorsEurope());
                Float stageHorsEu = safeFloat(res.getEmissionGesStagesHorsEurope());
                Float semHorsEu = safeFloat(res.getEmissionGesSemestresEtudiantsHorsEurope());
                mobiliteInternationalGlobal = proEu + stageEu + semEu + proHorsEu + stageHorsEu + semHorsEu
                        + safeFloat(res.getEmissionGesFormationContinueEurope())
                        + safeFloat(res.getEmissionGesFormationContinueHorsEurope());
            }
        }
        mobiliteInternationalGlobal = safeFloat(mobiliteInternationalGlobal);
        syntheseEGESResultatDto.setMobiliteInternationalGlobal(mobiliteInternationalGlobal);
        syntheseEGESResultatDto.setMobiliteInternationalParUsager(calculerParUsager(mobiliteInternationalGlobal, totalUsagers));

        // 7. Bâtiment, mobilier & parking
        DiagnosticCalculEGES.poste("Bâtiments et parkings");
        Long batimentImmobilisationMobilierOngletId = onglets != null ? onglets.getBatimentImmobilisationMobilierOnglet() : null;
        if (batimentImmobilisationMobilierOngletId == null) DiagnosticCalculEGES.signaler("Onglet Bâtiments absent.");
        Long parkingVoirieOngletId = onglets != null ? onglets.getParkingVoirieOnglet() : null;
        if (parkingVoirieOngletId == null) DiagnosticCalculEGES.signaler("Onglet Parkings absent.");

        Float totalPosteBatiment = 0.0f;
        Float totalPosteEntretien = 0.0f;
        Float totalPosteMobilier = 0.0f;
        if (batimentImmobilisationMobilierOngletId != null) {
            var res = lire(() -> batimentImmobilisationMobilierOngletService.getBatimentImmobilisationMobilierResult(batimentImmobilisationMobilierOngletId));
            if (res != null) {
                totalPosteBatiment = sousTotal(res.getTotalPosteBatiment());
                totalPosteEntretien = sousTotal(res.getTotalPosteEntretien());
                totalPosteMobilier = sousTotal(res.getTotalPosteMobilier());
            }
        }

        Float totalEmissionGESParking = 0.0f;
        if (parkingVoirieOngletId != null) {
            var res = lire(() -> parkingVoirieOngletService.getParkingVoirieResult(parkingVoirieOngletId));
            if (res != null) {
                totalEmissionGESParking = sousTotal(res.getTotalEmissionGES());
            }
        }

        if (surfaceTotaleBatiments == 0.0f && batimentImmobilisationMobilierOngletId != null) {
            try {
                var batOnglet = lire(() -> batimentImmobilisationMobilierOngletService.getBatimentImmobilisationMobilierOngletById(batimentImmobilisationMobilierOngletId));
                if (batOnglet != null && batOnglet.getBatimentExistantOuNeufConstruits() != null) {
                    surfaceTotaleBatiments = batOnglet.getBatimentExistantOuNeufConstruits().stream()
                            .map(BatimentExistantOuNeufConstruit::getSurfaceEnM2)
                            .filter(Objects::nonNull)
                            .reduce(0f, Float::sum);
                }
            } catch (RuntimeException ex) {
                DiagnosticCalculEGES.signaler("Surface des bâtiments indisponible.");
                log.warn("Échec du calcul de la surface", ex);
            }
        }

        Float batimentParkingGlobal = totalPosteBatiment + totalPosteEntretien + totalPosteMobilier + totalEmissionGESParking;
        batimentParkingGlobal = safeFloat(batimentParkingGlobal);
        syntheseEGESResultatDto.setBatimentParkingGlobal(batimentParkingGlobal);
        syntheseEGESResultatDto.setBatimentParkingParUsager(calculerParUsager(batimentParkingGlobal, totalUsagers));

        // 8. Numérique
        DiagnosticCalculEGES.poste("Numérique");
        Long numeriqueOngletId = onglets != null ? onglets.getNumeriqueOnglet() : null;
        if (numeriqueOngletId == null) DiagnosticCalculEGES.signaler("Onglet Numérique absent.");
        Float numeriqueGlobal = 0.0f;
        if (numeriqueOngletId != null) {
            var res = lire(() -> numeriqueOngletService.getNumeriqueResultat(numeriqueOngletId));
            if (res != null) {
                numeriqueGlobal = sousTotal(res.getTotalNumerique());
            }
        }
        syntheseEGESResultatDto.setNumeriqueGlobal(numeriqueGlobal);
        syntheseEGESResultatDto.setNumeriqueParUsager(calculerParUsager(numeriqueGlobal, totalUsagers));

        // 9. Autres immobilisations
        DiagnosticCalculEGES.poste("Autres immobilisations");
        Long autreImmobilisationOngletId = onglets != null ? onglets.getAutreImmobilisationOnglet() : null;
        if (autreImmobilisationOngletId == null) DiagnosticCalculEGES.signaler("Onglet Autres immobilisations absent.");
        Float totalPostePhotovoltaique = 0.0f;
        Float totalPosteBatimentAutre = 0.0f;
        if (autreImmobilisationOngletId != null) {
            var res = lire(() -> autreImmobilisationOngletService.getAutreImmobilisationResultat(autreImmobilisationOngletId));
            if (res != null) {
                totalPostePhotovoltaique = sousTotal(res.getTotalPostePhotovoltaique());
                totalPosteBatimentAutre = sousTotal(res.getTotalPosteBatiment());
            }
        }
        Float autreImmobilisationGlobal = totalPostePhotovoltaique + totalPosteBatimentAutre;
        autreImmobilisationGlobal = safeFloat(autreImmobilisationGlobal);
        syntheseEGESResultatDto.setAutreImmobilisationGlobal(autreImmobilisationGlobal);
        syntheseEGESResultatDto.setAutreImmobilisationParUsager(calculerParUsager(autreImmobilisationGlobal, totalUsagers));

        // 10. Achats
        DiagnosticCalculEGES.poste("Achats");
        Long achatOngletId = onglets != null ? onglets.getAchatOnglet() : null;
        if (achatOngletId == null) DiagnosticCalculEGES.signaler("Onglet Achats absent.");
        Float totalPosteAchat = 0.0f;
        Float totalPosteTextile = 0.0f;
        Float totalPosteRestauration = 0.0f;
        if (achatOngletId != null) {
            var res = lire(() -> achatOngletService.getAchatResultat(achatOngletId));
            if (res != null) {
                totalPosteAchat = sousTotal(res.getTotalPosteAchat());
                totalPosteTextile = sousTotal(res.getTotalPosteTextile());
                totalPosteRestauration = sousTotal(res.getTotalPosteRestauration());
            }
        }
        Float achatGlobal = totalPosteAchat + totalPosteTextile + totalPosteRestauration;
        achatGlobal = safeFloat(achatGlobal);
        syntheseEGESResultatDto.setAchatGlobal(achatGlobal);
        syntheseEGESResultatDto.setAchatParUsager(calculerParUsager(achatGlobal, totalUsagers));

        // 11. Déchets
        DiagnosticCalculEGES.poste("Déchets");
        Long dechetOngletId = onglets != null ? onglets.getDechetOnglet() : null;
        if (dechetOngletId == null) DiagnosticCalculEGES.signaler("Onglet Déchets absent.");
        Float dechetGlobal = 0.0f;
        Float totalEvite = 0.0f;
        if (dechetOngletId != null) {
            var res = lire(() -> dechetOngletService.getDechetResultat(dechetOngletId));
            if (res != null) {
                dechetGlobal = sousTotal(res.getTotalProduit());
                totalEvite = safeFloat(res.getTotalEvite());
            }
        }
        syntheseEGESResultatDto.setDechetGlobal(dechetGlobal);
        syntheseEGESResultatDto.setDechetParUsager(calculerParUsager(dechetGlobal, totalUsagers));

        // 12. Bilan global consolidé
        DiagnosticCalculEGES.poste("Total");
        float bilanCarboneTotalGlobal = safeFloat(syntheseEGESResultatDto.getEmissionFugitivesGlobal())
                + safeFloat(syntheseEGESResultatDto.getEnergieGlobal())
                + safeFloat(syntheseEGESResultatDto.getMobiliteDomicileTravailGlobal())
                + safeFloat(syntheseEGESResultatDto.getAutreMobiliteFrGlobal())
                + safeFloat(syntheseEGESResultatDto.getMobiliteInternationalGlobal())
                + safeFloat(syntheseEGESResultatDto.getBatimentParkingGlobal())
                + safeFloat(syntheseEGESResultatDto.getNumeriqueGlobal())
                + safeFloat(syntheseEGESResultatDto.getAutreImmobilisationGlobal())
                + safeFloat(syntheseEGESResultatDto.getAchatGlobal())
                + safeFloat(syntheseEGESResultatDto.getDechetGlobal());

        bilanCarboneTotalGlobal = safeFloat(bilanCarboneTotalGlobal);
        syntheseEGESResultatDto.setBilanCarboneTotalGlobal(bilanCarboneTotalGlobal);
        syntheseEGESResultatDto.setBilanCarboneTotalParUsager(calculerParUsager(bilanCarboneTotalGlobal, totalUsagers));

        surfaceTotaleBatiments = safeFloat(surfaceTotaleBatiments);
        syntheseEGESResultatDto.setSurfaceTotaleBatiments(surfaceTotaleBatiments);
        syntheseEGESResultatDto.setConsoEnergieFinaleParM2(consoEnergieFinaleParM2);
        syntheseEGESResultatDto.setConsoEnergiePrimaireParM2(consoEnergiePrimaireParM2);
        syntheseEGESResultatDto.setIntensiteCarboneParM2(intensiteCarboneParM2);
        if (surfaceTotaleBatiments != null && surfaceTotaleBatiments > 0 && bilanCarboneTotalGlobal > 0) {
            syntheseEGESResultatDto.setBilanCarboneTotalParM2(safeFloat((bilanCarboneTotalGlobal * 1000f) / surfaceTotaleBatiments));
        } else {
            syntheseEGESResultatDto.setBilanCarboneTotalParM2(safeFloat(0.0f));
        }

        // 13. Calcul des Scopes
        DiagnosticCalculEGES.poste("Scopes");
        float amontFioul = 571.0f;
        float amontBois = 0.0f;
        Float consoGaz = 0.0f, consoFioul = 0.0f, consoBois = 0.0f;
        Float consoGazOnglet = 0.0f, consoFioulOnglet = 0.0f, consoBoisOnglet = 0.0f;
        Float consoElecChauffage = 0.0f, consoElecSpecifique = 0.0f;
        Float consoElecChauffageOnglet = 0.0f, consoElecSpecifiqueOnglet = 0.0f;
        Float consoReseauVille = 0.0f, consoEau = 0.0f;

        if (energieOngletId != null && resultatEnergie != null) {
            var energieOnglet = lire(() -> energieOngletService.getEnergieOngletById(energieOngletId));
            if (energieOnglet != null) {
                if (energieOnglet.getUniteFioul() == EnumEnergie_UniteFioul.TONNE) {
                    amontFioul = 676.0f;
                } else if (energieOnglet.getUniteFioul() == EnumEnergie_UniteFioul.MWH_PCS) {
                    amontFioul = 37.0f;
                }

                if (energieOnglet.getUniteBois() == EnumEnergie_UniteBois.TONNE) {
                    amontBois = 51.1f;
                } else if (energieOnglet.getUniteBois() == EnumEnergie_UniteBois.MWH_PCS) {
                    amontBois = 16.4f;
                }

                consoGazOnglet = safeFloat(energieOnglet.getConsoGaz());
                consoFioulOnglet = safeFloat(energieOnglet.getConsoFioul());
                consoBoisOnglet = safeFloat(energieOnglet.getConsoBois());
                consoElecChauffageOnglet = safeFloat(energieOnglet.getConsoElecChauffage());
                consoElecSpecifiqueOnglet = safeFloat(energieOnglet.getConsoElecSpecifique());
            }

            var energieResultat = resultatEnergie;
            if (energieResultat != null) {
                consoGaz = safeFloat(energieResultat.getConsoGaz());
                consoFioul = safeFloat(energieResultat.getConsoFioul());
                consoBois = safeFloat(energieResultat.getConsoBois());
                consoElecChauffage = safeFloat(energieResultat.getConsoElecChauffage());
                consoElecSpecifique = safeFloat(energieResultat.getConsoElecSpecifique());
                consoReseauVille = safeFloat(energieResultat.getConsoReseauVille());
                consoEau = safeFloat(energieResultat.getConsoEau());
            }
        }

        syntheseEGESResultatDto.setEmissionDirecteCombustion(safeFloat(
                consoGaz + consoFioul + consoBois
                - (float) (consoGazOnglet * 0.385 / 1000.0)
                - (float) (consoFioulOnglet * amontFioul / 1000.0)
                - (float) (consoBoisOnglet * amontBois / 1000.0)
        ));
        syntheseEGESResultatDto.setEmissionDirecteMoteurThermique(totalEmissionGESPetrole);
        syntheseEGESResultatDto.setEmissionDirecteFugitives(emissionFugitivesGlobal);

        syntheseEGESResultatDto.setEmissionIndirecteConsoElec(safeFloat(
                consoElecChauffage + consoElecSpecifique
                - (float) (consoElecChauffageOnglet * 23.8 / 1000.0)
                - (float) (consoElecSpecifiqueOnglet * 13.8 / 1000.0)
                + totalEmissionGESElectrique
        ));
        syntheseEGESResultatDto.setEmissionIndirecteConsoVapeurChaleurFroid(consoReseauVille);

        syntheseEGESResultatDto.setEmissionNonIncluseDansDirectOuIndirecte(safeFloat(
                (float) (consoGazOnglet * 0.385 / 1000.0)
                + (float) (consoFioulOnglet * amontFioul / 1000.0)
                + (float) (consoBoisOnglet * amontBois / 1000.0)
                + (float) (consoElecChauffageOnglet * 23.8 / 1000.0)
                + (float) (consoElecSpecifiqueOnglet * 13.8 / 1000.0)
        ));

        syntheseEGESResultatDto.setAchatProduitOuService(safeFloat(totalPosteAchat + totalPosteTextile + totalPosteRestauration + consoEau));
        syntheseEGESResultatDto.setImmobilisationBien(safeFloat(
                totalPosteBatiment + totalPosteMobilier + totalPosteEntretien
                + totalEmissionGESParking + numeriqueGlobal + totalPostePhotovoltaique
                + totalPosteBatimentAutre + totalEmissionGESFabrication
        ));
        syntheseEGESResultatDto.setDechet(dechetGlobal);
        syntheseEGESResultatDto.setDeplacementProfessionnel(safeFloat(autreMobFrTotal + mobiliteInternationalGlobal));
        syntheseEGESResultatDto.setDeplacementDomicileTravail(mobiliteDomicileTravailGlobal);

        float totalScope = safeFloat(syntheseEGESResultatDto.getEmissionDirecteCombustion())
                + safeFloat(syntheseEGESResultatDto.getEmissionDirecteMoteurThermique())
                + safeFloat(syntheseEGESResultatDto.getEmissionDirecteFugitives())
                + safeFloat(syntheseEGESResultatDto.getEmissionIndirecteConsoElec())
                + safeFloat(syntheseEGESResultatDto.getEmissionIndirecteConsoVapeurChaleurFroid())
                + safeFloat(syntheseEGESResultatDto.getEmissionNonIncluseDansDirectOuIndirecte())
                + safeFloat(syntheseEGESResultatDto.getAchatProduitOuService())
                + safeFloat(syntheseEGESResultatDto.getImmobilisationBien())
                + safeFloat(syntheseEGESResultatDto.getDechet())
                + safeFloat(syntheseEGESResultatDto.getDeplacementProfessionnel())
                + safeFloat(syntheseEGESResultatDto.getDeplacementDomicileTravail());

        totalScope = safeFloat(totalScope);
        syntheseEGESResultatDto.setBilanCarboneTotalScope(totalScope);
        syntheseEGESResultatDto.setEmissionEvitee(totalEvite);

    }

    private <T> T lire(java.util.function.Supplier<T> lecture) {
        try {
            T resultat = lecture.get();
            if (resultat == null) DiagnosticCalculEGES.signaler("Résultat indisponible.");
            return resultat;
        } catch (RuntimeException ex) {
            DiagnosticCalculEGES.signaler("Calcul du poste impossible ; résultat partiel.");
            log.warn("Échec d'un poste de la synthèse EGES", ex);
            return null;
        }
    }

    private Float calculerParUsager(Float valeurGlobale, int totalUsagers) {
        if (totalUsagers <= 0 || valeurGlobale == null || !Float.isFinite(valeurGlobale)) {
            return null;
        }
        float valeur = (float) (valeurGlobale * 1000d / totalUsagers);
        if (!Float.isFinite(valeur)) {
            DiagnosticCalculEGES.signaler("Indicateur par usager non fini.");
            return null;
        }
        return valeur;
    }

    private float sousTotal(Float v) {
        if (v == null) DiagnosticCalculEGES.signaler("Sous-total non renseigné.");
        return safeFloat(v);
    }

    private float safeFloat(Float v) {
        if (v != null && !Float.isFinite(v)) {
            DiagnosticCalculEGES.signaler("Valeur non finie écartée du calcul.");
            return 0f;
        }
        return v == null ? 0f : v;
    }

    @Override
    public tcucl.back_tcucl.dto.SyntheseConsolideeDto getSyntheseConsolidee(Integer annee) {
        return consolider(annee, this::getSyntheseEGESResultat);
    }

    public tcucl.back_tcucl.dto.SyntheseConsolideeDto consolider(Integer annee,
            java.util.function.BiFunction<Long, Integer, SyntheseEGESResultatDto> lireSynthese) {
        tcucl.back_tcucl.dto.SyntheseConsolideeDto consolide = new tcucl.back_tcucl.dto.SyntheseConsolideeDto();
        consolide.setAnnee(annee);
        SyntheseEGESResultatDto total = new SyntheseEGESResultatDto();
        float fug = 0f, nrj = 0f, dom = 0f, mobFr = 0f, mobInt = 0f, bat = 0f, num = 0f, immob = 0f, achat = 0f, dechet = 0f, global = 0f;
        int effectif = 0;

        var toutesEntites = entiteService.getAllEntites();
        for (var entite : toutesEntites) {
            String typeUpper = entite.getType() != null ? entite.getType().toUpperCase() : "";
            String nomUpper = entite.getNom() != null ? entite.getNom().toUpperCase() : "";
            if (typeUpper.contains("SUPERADMIN") || "GLOBAL".equals(typeUpper) || "GLOBAL_DEFAULT".equals(nomUpper)) {
                continue;
            }
            SyntheseEGESResultatDto res;
            try {
                res = lireSynthese.apply(entite.getId(), annee);
                if (res == null) throw new IllegalStateException("Synthèse absente");
            } catch (RuntimeException ex) {
                log.warn("Échec de la synthèse pour entité {}", entite.getId(), ex);
                res = new SyntheseEGESResultatDto();
                res.ajouterAvertissementCalcul("Synthèse de l'établissement indisponible.");
            }
            for (String avertissement : res.getAvertissementsCalcul()) {
                total.ajouterAvertissementCalcul(entite.getNom() + " : " + avertissement);
            }
            tcucl.back_tcucl.dto.SyntheseConsolideeDto.EntiteSyntheseItemDto item = new tcucl.back_tcucl.dto.SyntheseConsolideeDto.EntiteSyntheseItemDto();
            item.setEntiteId(entite.getId());
            item.setEntiteNom(entite.getNom());
            item.setEntiteType(entite.getType());
            item.setSynthese(res);
            consolide.getEntites().add(item);

            try (var diagnostic = new DiagnosticCalculEGES(total)) {
                DiagnosticCalculEGES.poste("Consolidation — " + entite.getNom());
                fug += safeFloat(res.getEmissionFugitivesGlobal());
                nrj += safeFloat(res.getEnergieGlobal());
                dom += safeFloat(res.getMobiliteDomicileTravailGlobal());
                mobFr += safeFloat(res.getAutreMobiliteFrGlobal());
                mobInt += safeFloat(res.getMobiliteInternationalGlobal());
                bat += safeFloat(res.getBatimentParkingGlobal());
                num += safeFloat(res.getNumeriqueGlobal());
                immob += safeFloat(res.getAutreImmobilisationGlobal());
                achat += safeFloat(res.getAchatGlobal());
                dechet += safeFloat(res.getDechetGlobal());
                global += safeFloat(res.getBilanCarboneTotalGlobal());
                if (res.getEffectifTotal() != null) effectif += res.getEffectifTotal();
            }
        }

        try (var diagnostic = new DiagnosticCalculEGES(total)) {
            DiagnosticCalculEGES.poste("Consolidation");
            fug = safeFloat(fug); nrj = safeFloat(nrj); dom = safeFloat(dom);
            mobFr = safeFloat(mobFr); mobInt = safeFloat(mobInt); bat = safeFloat(bat);
            num = safeFloat(num); immob = safeFloat(immob); achat = safeFloat(achat);
            dechet = safeFloat(dechet); global = safeFloat(global);
        }

        total.setEmissionFugitivesGlobal(fug);
        total.setEnergieGlobal(nrj);
        total.setMobiliteDomicileTravailGlobal(dom);
        total.setAutreMobiliteFrGlobal(mobFr);
        total.setMobiliteInternationalGlobal(mobInt);
        total.setBatimentParkingGlobal(bat);
        total.setNumeriqueGlobal(num);
        total.setAutreImmobilisationGlobal(immob);
        total.setAchatGlobal(achat);
        total.setDechetGlobal(dechet);
        total.setBilanCarboneTotalGlobal(global);
        total.setEffectifTotal(effectif);

        total.setEmissionFugitivesParUsager(calculerParUsager(fug, effectif));
        total.setEnergieParUsager(calculerParUsager(nrj, effectif));
        total.setMobiliteDomicileTravailParUsager(calculerParUsager(dom, effectif));
        total.setAutreMobiliteFrParUsager(calculerParUsager(mobFr, effectif));
        total.setMobiliteInternationalParUsager(calculerParUsager(mobInt, effectif));
        total.setBatimentParkingParUsager(calculerParUsager(bat, effectif));
        total.setNumeriqueParUsager(calculerParUsager(num, effectif));
        total.setAutreImmobilisationParUsager(calculerParUsager(immob, effectif));
        total.setAchatParUsager(calculerParUsager(achat, effectif));
        total.setDechetParUsager(calculerParUsager(dechet, effectif));
        total.setBilanCarboneTotalParUsager(calculerParUsager(global, effectif));

        consolide.setNombreEntites(consolide.getEntites().size());
        consolide.setEffectifTotalConsolide(effectif);
        consolide.setBilanCarboneTotalConsolide(global);
        consolide.setTotalParPoste(total);
        return consolide;
    }

}

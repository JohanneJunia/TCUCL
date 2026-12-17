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
        DiagnosticCalculEGES.poste(PosteDiagnostic.GENERAL);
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
        DiagnosticCalculEGES.poste(PosteDiagnostic.FUGITIVES);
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
        DiagnosticCalculEGES.poste(PosteDiagnostic.ENERGIE);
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
        DiagnosticCalculEGES.poste(PosteDiagnostic.DOMICILE_TRAVAIL);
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
        DiagnosticCalculEGES.poste(PosteDiagnostic.AUTRES_DEPLACEMENTS_FRANCE);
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
        DiagnosticCalculEGES.poste(PosteDiagnostic.MOBILITE_INTERNATIONALE);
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
        DiagnosticCalculEGES.poste(PosteDiagnostic.BATIMENTS_PARKINGS);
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
        DiagnosticCalculEGES.poste(PosteDiagnostic.NUMERIQUE);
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
        DiagnosticCalculEGES.poste(PosteDiagnostic.AUTRES_IMMOBILISATIONS);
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
        DiagnosticCalculEGES.poste(PosteDiagnostic.ACHATS);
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
        DiagnosticCalculEGES.poste(PosteDiagnostic.DECHETS);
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
        DiagnosticCalculEGES.poste(PosteDiagnostic.TOTAL);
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
        boolean surfaceValide = surfaceTotaleBatiments != null && surfaceTotaleBatiments > 0;
        boolean surfaceEnergieValide = resultatEnergie != null && resultatEnergie.getSurfaceTotaleBatiments()!=null
                && Float.isFinite(resultatEnergie.getSurfaceTotaleBatiments()) && resultatEnergie.getSurfaceTotaleBatiments()>0;
        syntheseEGESResultatDto.setSurfaceTotaleBatiments(surfaceValide?surfaceTotaleBatiments:null);
        syntheseEGESResultatDto.setConsoEnergieFinaleParM2(surfaceEnergieValide?consoEnergieFinaleParM2:null);
        syntheseEGESResultatDto.setConsoEnergiePrimaireParM2(surfaceEnergieValide?consoEnergiePrimaireParM2:null);
        syntheseEGESResultatDto.setIntensiteCarboneParM2(surfaceEnergieValide?intensiteCarboneParM2:null);
        if (surfaceValide) {
            syntheseEGESResultatDto.setBilanCarboneTotalParM2(safeFloat((bilanCarboneTotalGlobal * 1000f) / surfaceTotaleBatiments));
        } else {
            syntheseEGESResultatDto.setBilanCarboneTotalParM2(null);
        }

        // 13. Calcul des Scopes
        DiagnosticCalculEGES.poste(PosteDiagnostic.SCOPES);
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

        // Contribution de chaque secteur aux postes de scope, mêmes formules que ci-dessus : sert à ventiler
        // un secteur recalculé dans un bilan réconcilié par secteur.
        var d = syntheseEGESResultatDto;
        d.ventiler("FUGITIVES", "emissionDirecteFugitives", emissionFugitivesGlobal);
        d.ventiler("ENERGIE", "emissionDirecteCombustion", d.getEmissionDirecteCombustion());
        d.ventiler("ENERGIE", "emissionIndirecteConsoElec", safeFloat(safeFloat(d.getEmissionIndirecteConsoElec()) - safeFloat(totalEmissionGESElectrique)));
        d.ventiler("ENERGIE", "emissionIndirecteConsoVapeurChaleurFroid", consoReseauVille);
        d.ventiler("ENERGIE", "emissionNonIncluseDansDirectOuIndirecte", d.getEmissionNonIncluseDansDirectOuIndirecte());
        d.ventiler("ENERGIE", "achatProduitOuService", consoEau);
        d.ventiler("DOMICILE", "deplacementDomicileTravail", mobiliteDomicileTravailGlobal);
        d.ventiler("FRANCE", "deplacementProfessionnel", autreMobFrTotal);
        d.ventiler("FRANCE", "emissionDirecteMoteurThermique", totalEmissionGESPetrole);
        d.ventiler("FRANCE", "emissionIndirecteConsoElec", totalEmissionGESElectrique);
        d.ventiler("FRANCE", "immobilisationBien", totalEmissionGESFabrication);
        d.ventiler("INTERNATIONAL", "deplacementProfessionnel", mobiliteInternationalGlobal);
        d.ventiler("BATIMENTS", "immobilisationBien", batimentParkingGlobal);
        d.ventiler("NUMERIQUE", "immobilisationBien", numeriqueGlobal);
        d.ventiler("IMMOBILISATIONS", "immobilisationBien", autreImmobilisationGlobal);
        d.ventiler("ACHATS", "achatProduitOuService", achatGlobal);
        d.ventiler("DECHETS", "dechet", dechetGlobal);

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
            if(res.isBilanReconcilie()) total.setSourceBilan("CONSOLIDE_MIXTE");
            for(String limite:res.getLimitesBilan())total.ajouterLimiteBilan(entite.getNom()+" : "+limite);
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

        var resultats = consolide.getEntites().stream().map(tcucl.back_tcucl.dto.SyntheseConsolideeDto.EntiteSyntheseItemDto::getSynthese).toList();
        if (resultats.stream().anyMatch(SyntheseEGESResultatDto::isBilanHistorique)) {
            total.setBilanHistorique(true);
            var notes = resultats.stream().map(SyntheseEGESResultatDto::getNoteReconciliationScopes)
                    .filter(java.util.Objects::nonNull).toList();
            if (!notes.isEmpty()) total.setNoteReconciliationScopes(notes.size()+" bilan(s) historique(s) réconcilié(s). Voir les décisions par établissement.");
            if (!"CONSOLIDE_MIXTE".equals(total.getSourceBilan())) {
                total.setEmissionDirecteCombustion(sommeHistorique(resultats, SyntheseEGESResultatDto::getEmissionDirecteCombustion));
                total.setEmissionDirecteMoteurThermique(sommeHistorique(resultats, SyntheseEGESResultatDto::getEmissionDirecteMoteurThermique));
                total.setEmissionDirecteHorsEnergie(sommeHistorique(resultats, SyntheseEGESResultatDto::getEmissionDirecteHorsEnergie));
                total.setEmissionDirecteFugitives(sommeHistorique(resultats, SyntheseEGESResultatDto::getEmissionDirecteFugitives));
                total.setEmissionBiomasse(sommeHistorique(resultats, SyntheseEGESResultatDto::getEmissionBiomasse));
                total.setEmissionIndirecteConsoElec(sommeHistorique(resultats, SyntheseEGESResultatDto::getEmissionIndirecteConsoElec));
                total.setEmissionIndirecteConsoVapeurChaleurFroid(sommeHistorique(resultats, SyntheseEGESResultatDto::getEmissionIndirecteConsoVapeurChaleurFroid));
                total.setEmissionNonIncluseDansDirectOuIndirecte(sommeHistorique(resultats, SyntheseEGESResultatDto::getEmissionNonIncluseDansDirectOuIndirecte));
                total.setAchatProduitOuService(sommeHistorique(resultats, SyntheseEGESResultatDto::getAchatProduitOuService));
                total.setImmobilisationBien(sommeHistorique(resultats, SyntheseEGESResultatDto::getImmobilisationBien));
                total.setDechet(sommeHistorique(resultats, SyntheseEGESResultatDto::getDechet));
                total.setTransportMarchandiseAmont(sommeHistorique(resultats, SyntheseEGESResultatDto::getTransportMarchandiseAmont));
                total.setDeplacementProfessionnel(sommeHistorique(resultats, SyntheseEGESResultatDto::getDeplacementProfessionnel));
                total.setLeasingAmont(sommeHistorique(resultats, SyntheseEGESResultatDto::getLeasingAmont));
                total.setInvestissement(sommeHistorique(resultats, SyntheseEGESResultatDto::getInvestissement));
                total.setTransportVisiteursClients(sommeHistorique(resultats, SyntheseEGESResultatDto::getTransportVisiteursClients));
                total.setTransportMarchandiseAval(sommeHistorique(resultats, SyntheseEGESResultatDto::getTransportMarchandiseAval));
                total.setUtilisationProduitVendu(sommeHistorique(resultats, SyntheseEGESResultatDto::getUtilisationProduitVendu));
                total.setFinVieProduitVendu(sommeHistorique(resultats, SyntheseEGESResultatDto::getFinVieProduitVendu));
                total.setFranchiseAval(sommeHistorique(resultats, SyntheseEGESResultatDto::getFranchiseAval));
                total.setLeasingAval(sommeHistorique(resultats, SyntheseEGESResultatDto::getLeasingAval));
                total.setDeplacementDomicileTravail(sommeHistorique(resultats, SyntheseEGESResultatDto::getDeplacementDomicileTravail));
                total.setAutreEmissionIndirecte(sommeHistorique(resultats, SyntheseEGESResultatDto::getAutreEmissionIndirecte));
                total.setBilanCarboneTotalScope(sommeHistorique(resultats, SyntheseEGESResultatDto::getBilanCarboneTotalScope));
                total.setEmissionEvitee(sommeHistorique(resultats, SyntheseEGESResultatDto::getEmissionEvitee));
            } else {
                // Sources mixtes : chaque établissement contribue par la ventilation de sa source active (formulaires
                // recalculés, classeur réconcilié ou, pour un bilan réconcilié par secteur, ses scopes historiques de
                // référence, ajustés aux secteurs recalculés). Résultat indicatif, présenté à part du bilan par secteur.
                var vues = resultats.stream().map(SyntheseEGESServiceImpl::scopesActifs).toList();
                var reference = new SyntheseEGESResultatDto();
                reference.setBilanHistorique(true);
                for (var champ : CHAMPS_SCOPES) champ.set().accept(reference, sommeHistorique(vues, champ.get()));
                total.setReferenceHistorique(reference);
                long sansVentilation = vues.stream().filter(v -> v.getBilanCarboneTotalScope() == null).count();
                total.ajouterLimiteBilan("Scopes consolidés indicatifs : chaque établissement contribue par la ventilation de sa source active"
                        + " (bilans réconciliés par secteur : scopes du classeur ajustés aux secteurs recalculés)."
                        + (sansVentilation > 0 ? " " + sansVentilation + " établissement(s) sans ventilation par scope : total partiel." : ""));
            }
            boolean surfacesCompletes = resultats.stream().allMatch(r -> r.getSurfaceTotaleBatiments() != null && r.getSurfaceTotaleBatiments() > 0);
            if (surfacesCompletes) {
                float surface = sommeHistorique(resultats,SyntheseEGESResultatDto::getSurfaceTotaleBatiments);
                total.setSurfaceTotaleBatiments(surface);
                total.setBilanCarboneTotalParM2(global * 1000f / surface);
                total.setConsoEnergieFinaleParM2(moyenneSurfacique(resultats,SyntheseEGESResultatDto::getConsoEnergieFinaleParM2,surface));
                total.setConsoEnergiePrimaireParM2(moyenneSurfacique(resultats,SyntheseEGESResultatDto::getConsoEnergiePrimaireParM2,surface));
                total.setIntensiteCarboneParM2(moyenneSurfacique(resultats,SyntheseEGESResultatDto::getIntensiteCarboneParM2,surface));
            } else if("CONSOLIDE_MIXTE".equals(total.getSourceBilan())) total.ajouterLimiteBilan("Consolidation : surfaces incomplètes, ratios par m² indisponibles.");
            else total.ajouterAvertissementCalcul("Consolidation : surfaces incomplètes, ratios par m² indisponibles.");
        }
        consolide.setNombreEntites(consolide.getEntites().size());
        consolide.setEffectifTotalConsolide(effectif);
        consolide.setBilanCarboneTotalConsolide(global);
        consolide.setTotalParPoste(total);
        return consolide;
    }

    private record ChampScope(java.util.function.Function<SyntheseEGESResultatDto,Float> get,
                              java.util.function.BiConsumer<SyntheseEGESResultatDto,Float> set) {}
    private static final java.util.List<ChampScope> CHAMPS_SCOPES = java.util.List.of(
            new ChampScope(SyntheseEGESResultatDto::getEmissionDirecteCombustion, SyntheseEGESResultatDto::setEmissionDirecteCombustion),
            new ChampScope(SyntheseEGESResultatDto::getEmissionDirecteMoteurThermique, SyntheseEGESResultatDto::setEmissionDirecteMoteurThermique),
            new ChampScope(SyntheseEGESResultatDto::getEmissionDirecteHorsEnergie, SyntheseEGESResultatDto::setEmissionDirecteHorsEnergie),
            new ChampScope(SyntheseEGESResultatDto::getEmissionDirecteFugitives, SyntheseEGESResultatDto::setEmissionDirecteFugitives),
            new ChampScope(SyntheseEGESResultatDto::getEmissionBiomasse, SyntheseEGESResultatDto::setEmissionBiomasse),
            new ChampScope(SyntheseEGESResultatDto::getEmissionIndirecteConsoElec, SyntheseEGESResultatDto::setEmissionIndirecteConsoElec),
            new ChampScope(SyntheseEGESResultatDto::getEmissionIndirecteConsoVapeurChaleurFroid, SyntheseEGESResultatDto::setEmissionIndirecteConsoVapeurChaleurFroid),
            new ChampScope(SyntheseEGESResultatDto::getEmissionNonIncluseDansDirectOuIndirecte, SyntheseEGESResultatDto::setEmissionNonIncluseDansDirectOuIndirecte),
            new ChampScope(SyntheseEGESResultatDto::getAchatProduitOuService, SyntheseEGESResultatDto::setAchatProduitOuService),
            new ChampScope(SyntheseEGESResultatDto::getImmobilisationBien, SyntheseEGESResultatDto::setImmobilisationBien),
            new ChampScope(SyntheseEGESResultatDto::getDechet, SyntheseEGESResultatDto::setDechet),
            new ChampScope(SyntheseEGESResultatDto::getTransportMarchandiseAmont, SyntheseEGESResultatDto::setTransportMarchandiseAmont),
            new ChampScope(SyntheseEGESResultatDto::getDeplacementProfessionnel, SyntheseEGESResultatDto::setDeplacementProfessionnel),
            new ChampScope(SyntheseEGESResultatDto::getLeasingAmont, SyntheseEGESResultatDto::setLeasingAmont),
            new ChampScope(SyntheseEGESResultatDto::getInvestissement, SyntheseEGESResultatDto::setInvestissement),
            new ChampScope(SyntheseEGESResultatDto::getTransportVisiteursClients, SyntheseEGESResultatDto::setTransportVisiteursClients),
            new ChampScope(SyntheseEGESResultatDto::getTransportMarchandiseAval, SyntheseEGESResultatDto::setTransportMarchandiseAval),
            new ChampScope(SyntheseEGESResultatDto::getUtilisationProduitVendu, SyntheseEGESResultatDto::setUtilisationProduitVendu),
            new ChampScope(SyntheseEGESResultatDto::getFinVieProduitVendu, SyntheseEGESResultatDto::setFinVieProduitVendu),
            new ChampScope(SyntheseEGESResultatDto::getFranchiseAval, SyntheseEGESResultatDto::setFranchiseAval),
            new ChampScope(SyntheseEGESResultatDto::getLeasingAval, SyntheseEGESResultatDto::setLeasingAval),
            new ChampScope(SyntheseEGESResultatDto::getDeplacementDomicileTravail, SyntheseEGESResultatDto::setDeplacementDomicileTravail),
            new ChampScope(SyntheseEGESResultatDto::getAutreEmissionIndirecte, SyntheseEGESResultatDto::setAutreEmissionIndirecte),
            new ChampScope(SyntheseEGESResultatDto::getBilanCarboneTotalScope, SyntheseEGESResultatDto::setBilanCarboneTotalScope),
            new ChampScope(SyntheseEGESResultatDto::getEmissionEvitee, SyntheseEGESResultatDto::setEmissionEvitee));

    /** Ventilation par scope de la source active d'un établissement. */
    static SyntheseEGESResultatDto scopesActifs(SyntheseEGESResultatDto r) {
        if (!r.isBilanReconcilie()) return r;
        if (r.getScopesAjustes() != null) return r.getScopesAjustes();
        var vue = new SyntheseEGESResultatDto();
        var ref = r.getReferenceHistorique();
        if (ref == null) return vue;
        for (var champ : CHAMPS_SCOPES) champ.set().accept(vue, champ.get().apply(ref));
        // Ajustement indicatif des déchets validé dans le bilan réconcilié.
        if (r.getDechetScopeAjuste() != null && r.getTotalScopeAjuste() != null) {
            vue.setDechet(r.getDechetScopeAjuste());
            vue.setBilanCarboneTotalScope(r.getTotalScopeAjuste());
        }
        return vue;
    }

    // Une valeur absente ne devient pas un zéro. Les sous-totaux connus restent affichables.
    private static Float sommeHistorique(java.util.List<SyntheseEGESResultatDto> resultats,
            java.util.function.Function<SyntheseEGESResultatDto,Float> champ) {
        if (resultats.stream().noneMatch(r -> champ.apply(r) != null)) return null;
        return (float) resultats.stream().map(champ).filter(java.util.Objects::nonNull).mapToDouble(Float::doubleValue).sum();
    }

    private static Float moyenneSurfacique(java.util.List<SyntheseEGESResultatDto> resultats,
            java.util.function.Function<SyntheseEGESResultatDto,Float> champ,float surface) {
        if (resultats.stream().anyMatch(r -> champ.apply(r) == null)) return null;
        return (float)(resultats.stream().mapToDouble(r -> (double) champ.apply(r) * r.getSurfaceTotaleBatiments()).sum() / surface);
    }
}

package tcucl.back_tcucl.service.impl;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.exceptionPersonnalisee.NonTrouveGeneralCustomException;
import tcucl.back_tcucl.manager.FacteurEmissionManager;
import tcucl.back_tcucl.service.FacteurEmissionService;
import net.objecthunter.exp4j.Expression;
import net.objecthunter.exp4j.ExpressionBuilder;
import org.apache.poi.ss.util.CellReference;

import tcucl.back_tcucl.dto.ReferentielFacteursDto.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class FacteurEmissionServiceImpl implements FacteurEmissionService {

    private static final Logger log = LoggerFactory.getLogger(FacteurEmissionServiceImpl.class);

    private final FacteurEmissionManager facteurEmissionManager;

    public FacteurEmissionServiceImpl(FacteurEmissionManager facteurEmissionManager) {
        this.facteurEmissionManager = facteurEmissionManager;
    }

    private record Cle(String categorie, String type, String unite) {}
    private record Classeur(String nom, byte[] contenu, String hash, Map<Cle, FacteurEmission> facteurs) {}

    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Etat etatAnnuel(int annee) {
        verifierAnnee(annee);
        return etat(annee, facteurEmissionManager.facteursDeAnnee(annee));
    }

    private Etat etat(int annee, List<FacteurEmission> facteurs) {
        return new Etat(annee, facteurs.size(), facteurs.isEmpty() ? null : facteurEmissionManager.fichierDeAnnee(annee),
                facteurEmissionManager.anneeEffective(annee));
    }

    @Override
    @Transactional
    public Apercu previsualiser(MultipartFile file, int annee) {
        Classeur classeur = lire(file, annee);
        facteurEmissionManager.verrouillerAnnee(annee);
        return comparer(annee, classeur);
    }

    @Override
    @Transactional
    public Etat confirmer(MultipartFile file, int annee, String empreinte) {
        Classeur classeur = lire(file, annee);
        facteurEmissionManager.verrouillerAnnee(annee);
        Apercu apercu = comparer(annee, classeur);
        if (!apercu.empreinte().equals(empreinte)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le référentiel ou le fichier a changé. Demandez un nouvel aperçu.");
        }
        enregistrer(annee, classeur);
        return etatAnnuel(annee);
    }

    @Override
    @Transactional
    public void initialiserReferentiel(MultipartFile file, int annee) {
        Classeur classeur = lire(file, annee);
        facteurEmissionManager.verrouillerAnnee(annee);
        if (!facteurEmissionManager.facteursDeAnnee(annee).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Un référentiel existe déjà pour cette année. Prévisualisez puis confirmez le remplacement.");
        }
        enregistrer(annee, classeur);
    }

    @Override
    @Transactional
    public void importFacteurEmissionFromExcel(MultipartFile file, int annee) {
        Classeur classeur = lire(file, annee);
        facteurEmissionManager.verrouillerAnnee(annee);
        enregistrer(annee, classeur);
    }

    private void enregistrer(int annee, Classeur classeur) {
        facteurEmissionManager.deleteByAnneeValidite(annee);
        classeur.facteurs().values().forEach(facteurEmissionManager::save);
        facteurEmissionManager.enregistrerFichier(annee, classeur.nom(), classeur.contenu(), classeur.hash());
    }

    private Apercu comparer(int annee, Classeur classeur) {
        List<FacteurEmission> actuels = facteurEmissionManager.facteursDeAnnee(annee);
        Etat etat = etat(annee, actuels);
        Map<Cle, Float> valeurs = new LinkedHashMap<>();
        for (FacteurEmission facteur : actuels) {
            valeurs.put(cle(facteur), facteur.getFacteurEmission());
        }
        List<Difference> differences = new ArrayList<>();
        int ajouts = 0, modifications = 0, suppressions = 0;
        for (var entree : classeur.facteurs().entrySet()) {
            Cle cle = entree.getKey();
            Float valeur = entree.getValue().getFacteurEmission();
            boolean present = valeurs.containsKey(cle);
            Float ancienne = valeurs.remove(cle);
            if (!present) {
                ajouts++;
                differences.add(new Difference(cle.categorie(), cle.type(), cle.unite(), null, valeur, "AJOUT"));
            } else if (!Objects.equals(ancienne, valeur)) {
                modifications++;
                differences.add(new Difference(cle.categorie(), cle.type(), cle.unite(), ancienne, valeur, "MODIFICATION"));
            }
        }
        for (var entree : valeurs.entrySet()) {
            Cle cle = entree.getKey();
            suppressions++;
            differences.add(new Difference(cle.categorie(), cle.type(), cle.unite(), entree.getValue(), null, "SUPPRESSION"));
        }
        // L'empreinte lie le fichier à l'année et à l'état exact de la base avant écriture.
        StringBuilder contenu = new StringBuilder();
        ajouterEmpreinte(contenu, annee, classeur.hash(), etat.fichier());
        for (FacteurEmission facteur : actuels) {
            ajouterEmpreinte(contenu, facteur.getCategorie(), facteur.getType(), facteur.getUnite(),
                    facteur.getFacteurEmission());
        }
        return new Apercu(etat, classeur.nom(), sha256(contenu.toString().getBytes(StandardCharsets.UTF_8)),
                classeur.facteurs().size(), ajouts, modifications, suppressions, List.copyOf(differences));
    }

    private void ajouterEmpreinte(StringBuilder cible, Object... valeurs) {
        for (Object valeur : valeurs) {
            String texte = Objects.toString(valeur, "");
            cible.append(texte.length()).append(':').append(texte);
        }
    }

    private static String sha256(byte[] contenu) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenu));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private Cle cle(FacteurEmission facteur) {
        return new Cle(facteur.getCategorie(), facteur.getType(), facteur.getUnite());
    }

    private void verifierAnnee(int annee) {
        if (annee < 1900 || annee > 9999) throw new tcucl.back_tcucl.exceptionPersonnalisee.DonneeInvalideException("Année invalide");
    }

    private Classeur lire(MultipartFile file, int annee) {
        verifierAnnee(annee);
        Map<Cle, FacteurEmission> facteurs = new LinkedHashMap<>();
        try {
            byte[] contenu = file.getBytes();
            try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(contenu))) {
                Sheet sheet = workbook.getSheetAt(0);
                for (int i = 3; i <= sheet.getLastRowNum(); i++) {
                    Row row = sheet.getRow(i);
                    if (row == null) continue;
                    String categorie = getCellValue(row.getCell(0));
                    String type = getCellValue(row.getCell(1));
                    if (categorie == null || categorie.isBlank() || type == null || type.isBlank()) continue;
                    try {
                        Float facteur = parseFloatSafe(row.getCell(2), sheet);
                        if (!Float.isFinite(facteur)) throw new tcucl.back_tcucl.exceptionPersonnalisee.DonneeInvalideException("Valeur non finie");
                        String unite = getCellValue(row.getCell(3));
                        FacteurEmission fe = new FacteurEmission();
                        fe.setAnneeValidite(annee);
                        fe.setCategorie(categorie.strip());
                        fe.setType(type.strip());
                        fe.setFacteurEmission(facteur);
                        fe.setUnite(unite != null ? unite.strip() : "");
                        if (facteurs.putIfAbsent(cle(fe), fe) != null) {
                            throw new tcucl.back_tcucl.exceptionPersonnalisee.DonneeInvalideException("Doublon de catégorie, type et unité");
                        }
                    } catch (Exception e) {
                        throw new tcucl.back_tcucl.exceptionPersonnalisee.DonneeInvalideException("Facteur invalide ligne " + (i + 1) + " : " + (e instanceof tcucl.back_tcucl.exceptionPersonnalisee.DonneeInvalideException ? e.getMessage() : "valeur ou format invalide"), e);
                    }
                }
            }
            if (facteurs.isEmpty()) throw new tcucl.back_tcucl.exceptionPersonnalisee.DonneeInvalideException("Aucun facteur à importer");
            String nom = Objects.toString(file.getOriginalFilename(), "facteurs.xlsx");
            return new Classeur(nom, contenu, sha256(contenu), facteurs);
        } catch (java.io.IOException | org.apache.poi.openxml4j.exceptions.NotOfficeXmlFileException e) {
            throw new tcucl.back_tcucl.exceptionPersonnalisee.DonneeInvalideException("Classeur illisible", e);
        }
    }

    @Override
    public FacteurEmission findByCategorieAndTypeAndUnite(int annee, String categorie, String type, String unite){
        String cleanCat = categorie != null ? categorie.strip() : null;
        String cleanType = type != null ? type.strip() : null;
        String cleanUnite = unite != null ? unite.strip() : null;
        var prioritaire=tcucl.back_tcucl.historique.FacteursRecalculHistorique.prioritaire(
                annee,cleanCat,cleanType,cleanUnite);
        if(prioritaire!=null)return prioritaire;
        try {
            FacteurEmission facteur = facteurEmissionManager.findByCategorieAndTypeAndUnite(annee, cleanCat, cleanType, cleanUnite);
            if (facteur != null && facteur.getFacteurEmission() != null
                    && Float.isFinite(facteur.getFacteurEmission())) return facteur;
            throw new NonTrouveGeneralCustomException("Facteur absent ou non fini");
        } catch (NonTrouveGeneralCustomException e) {
            FacteurEmission historique=tcucl.back_tcucl.historique.FacteursRecalculHistorique.secours(annee,cleanCat,cleanType,cleanUnite);
            if(historique!=null)return historique;
            DiagnosticCalculEGES.facteur(annee, cleanCat, cleanType, cleanUnite);
            log.warn("Facteur d'émission introuvable pour categorie={} type={} unite={}, fallback à 0", cleanCat, cleanType, cleanUnite);
            FacteurEmission facteurEmission = new FacteurEmission();
            facteurEmission.setCategorie(cleanCat);
            facteurEmission.setType(cleanType);
            facteurEmission.setUnite(cleanUnite);
            facteurEmission.setFacteurEmission(0f);
            return facteurEmission;
        }
    }

    @Override
    public FacteurEmission findByCategorieAndType(int annee, String categorie, String type) {
        String cleanCat = categorie != null ? categorie.strip() : null;
        String cleanType = type != null ? type.strip() : null;
        var prioritaire=tcucl.back_tcucl.historique.FacteursRecalculHistorique.prioritaire(
                annee,cleanCat,cleanType,null);
        if(prioritaire!=null)return prioritaire;
        try {
            FacteurEmission facteur = facteurEmissionManager.findByCategorieAndType(annee, cleanCat, cleanType);
            if (facteur != null && facteur.getFacteurEmission() != null
                    && Float.isFinite(facteur.getFacteurEmission())) return facteur;
            throw new NonTrouveGeneralCustomException("Facteur absent ou non fini");
        } catch (NonTrouveGeneralCustomException e) {
            FacteurEmission historique=tcucl.back_tcucl.historique.FacteursRecalculHistorique.secours(annee,cleanCat,cleanType,null);
            if(historique!=null)return historique;
            DiagnosticCalculEGES.facteur(annee, cleanCat, cleanType, null);
            log.warn("Facteur d'émission introuvable pour categorie={} type={}, fallback à 0", cleanCat, cleanType);
            FacteurEmission facteurEmission = new FacteurEmission();
            facteurEmission.setCategorie(cleanCat);
            facteurEmission.setType(cleanType);
            facteurEmission.setFacteurEmission(0f);
            return facteurEmission;
        }
    }

    private String getCellValue(Cell cell) {
        if (cell == null) return null;

        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().trim();
            case NUMERIC -> String.valueOf(cell.getNumericCellValue());
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> cell.getCellFormula();
            case BLANK -> null;
            default -> null;
        };
    }

    private Float parseFloatSafe(Cell cell, Sheet sheet) {
        try {
            if (cell == null) return 0.0f;

            if (cell.getCellType() == CellType.NUMERIC) {
                return (float) cell.getNumericCellValue();
            }

            String formula = getCellValue(cell);
            if (formula == null || formula.isBlank()) return 0.0f;

            formula = formula.replace(",", ".");

            // Recherche toutes les références de cellules (ex: C4, B12...)
            Pattern cellRefPattern = Pattern.compile("\\b([A-Z]+[0-9]+)\\b");
            Matcher matcher = cellRefPattern.matcher(formula);
            while (matcher.find()) {
                String ref = matcher.group(1);
                CellReference cellRef = new CellReference(ref);
                Row refRow = sheet.getRow(cellRef.getRow());
                if (refRow != null) {
                    Cell refCell = refRow.getCell(cellRef.getCol());
                    float value = parseFloatSafe(refCell, sheet);
                    formula = formula.replace(ref, String.valueOf(value));
                } else {
                    formula = formula.replace(ref, "0");
                }
            }

            // Évalue l'expression mathématique
            Expression exp = new ExpressionBuilder(formula).build();
            return (float) exp.evaluate();

        } catch (Exception e) {
            throw new tcucl.back_tcucl.exceptionPersonnalisee.DonneeInvalideException("Valeur de facteur invalide", e);
        }
    }



}

package tcucl.back_tcucl.historique;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto;

/** Hypothèses déterministes, jamais une preuve comptable ni une correction automatique. */
public final class ReconciliationScopes {
    private static final BigDecimal TOLERANCE = new BigDecimal("0.01");
    private static final int MAX_HYPOTHESES = 100;
    public enum Poste {
        FUGITIVES("emissionDirecteFugitives","Émissions directes fugitives",1),
        DOMICILE_TRAVAIL("deplacementDomicileTravail","Déplacements domicile-travail",3),
        DECHETS("dechet","Déchets",3),
        ACHATS("achatProduitOuService","Achats de produits ou services",3),
        IMMOBILISATIONS("immobilisationBien","Immobilisations de biens",3),
        DEPLACEMENTS_PROFESSIONNELS("deplacementProfessionnel","Déplacements professionnels",3),
        AUTRES_EMISSIONS_INDIRECTES("autreEmissionIndirecte","Autres émissions indirectes",3),
        // Postes énergie : utilisés seulement par la répartition manuelle (jamais par les hypothèses automatiques).
        COMBUSTION("emissionDirecteCombustion","Émissions directes des sources fixes de combustion",1),
        MOTEUR_THERMIQUE("emissionDirecteMoteurThermique","Émissions directes des sources mobiles à moteur thermique",1),
        ELECTRICITE("emissionIndirecteConsoElec","Émissions indirectes liées à la consommation d'électricité",2),
        RESEAU_CHALEUR("emissionIndirecteConsoVapeurChaleurFroid","Émissions indirectes liées à la vapeur, chaleur, froid",2),
        ENERGIE_AMONT("emissionNonIncluseDansDirectOuIndirecte","Émissions liées à l'énergie non incluses (amont)",3);
        final String champ, libelle;
        final int scope;
        Poste(String champ,String libelle,int scope) { this.champ=champ; this.libelle=libelle; this.scope=scope; }
        void appliquer(SyntheseEGESResultatDto dto,float v) {
            switch(this) {
                case FUGITIVES -> dto.setEmissionDirecteFugitives(v);
                case DOMICILE_TRAVAIL -> dto.setDeplacementDomicileTravail(v);
                case DECHETS -> dto.setDechet(v);
                case ACHATS -> dto.setAchatProduitOuService(v);
                case IMMOBILISATIONS -> dto.setImmobilisationBien(v);
                case DEPLACEMENTS_PROFESSIONNELS -> dto.setDeplacementProfessionnel(v);
                case AUTRES_EMISSIONS_INDIRECTES -> dto.setAutreEmissionIndirecte(v);
                case COMBUSTION -> dto.setEmissionDirecteCombustion(v);
                case MOTEUR_THERMIQUE -> dto.setEmissionDirecteMoteurThermique(v);
                case ELECTRICITE -> dto.setEmissionIndirecteConsoElec(v);
                case RESEAU_CHALEUR -> dto.setEmissionIndirecteConsoVapeurChaleurFroid(v);
                case ENERGIE_AMONT -> dto.setEmissionNonIncluseDansDirectOuIndirecte(v);
            }
        }
        Float lire(SyntheseEGESResultatDto dto) {
            return switch(this) {
                case FUGITIVES -> dto.getEmissionDirecteFugitives();
                case DOMICILE_TRAVAIL -> dto.getDeplacementDomicileTravail();
                case DECHETS -> dto.getDechet();
                case ACHATS -> dto.getAchatProduitOuService();
                case IMMOBILISATIONS -> dto.getImmobilisationBien();
                case DEPLACEMENTS_PROFESSIONNELS -> dto.getDeplacementProfessionnel();
                case AUTRES_EMISSIONS_INDIRECTES -> dto.getAutreEmissionIndirecte();
                case COMBUSTION -> dto.getEmissionDirecteCombustion();
                case MOTEUR_THERMIQUE -> dto.getEmissionDirecteMoteurThermique();
                case ELECTRICITE -> dto.getEmissionIndirecteConsoElec();
                case RESEAU_CHALEUR -> dto.getEmissionIndirecteConsoVapeurChaleurFroid();
                case ENERGIE_AMONT -> dto.getEmissionNonIncluseDansDirectOuIndirecte();
            };
        }
    }

    /** Répartition saisie par l'utilisateur : un montant oublié, l'onglet d'origine et le poste de scope retenu. */
    public record LigneManuelle(String secteur,Poste poste,BigDecimal montant) {}
    public record PosteManuel(Poste poste,String libelle,int scope) {
        PosteManuel(Poste p) { this(p,p.libelle,p.scope); }
    }
    public record SecteurManuel(String secteur,List<PosteManuel> postes) {}
    private static SecteurManuel secteur(String nom,Poste... postes) {
        return new SecteurManuel(nom,Arrays.stream(postes).map(PosteManuel::new).toList());
    }
    /** Postes proposés par onglet ; le premier est proposé par défaut. */
    public static final List<SecteurManuel> SECTEURS_MANUELS = List.of(
        secteur("Emissions fugitives",Poste.FUGITIVES),
        // L'eau, comptée dans l'onglet Énergie des anciens classeurs, relève des achats (poste 9).
        secteur("Energie",Poste.COMBUSTION,Poste.ELECTRICITE,Poste.RESEAU_CHALEUR,Poste.ENERGIE_AMONT,Poste.ACHATS),
        secteur("Déplacements domicile - travail",Poste.DOMICILE_TRAVAIL),
        // Flotte de véhicules : carburant (scope 1), recharge (scope 2), fabrication (immobilisations).
        secteur("Autres déplacements France",Poste.DEPLACEMENTS_PROFESSIONNELS,Poste.MOTEUR_THERMIQUE,Poste.ELECTRICITE,Poste.IMMOBILISATIONS),
        secteur("Déplacements internationaux",Poste.DEPLACEMENTS_PROFESSIONNELS,Poste.AUTRES_EMISSIONS_INDIRECTES),
        secteur("Bâtiments, mobilier et parkings",Poste.IMMOBILISATIONS),
        secteur("Numérique",Poste.IMMOBILISATIONS,Poste.ACHATS),
        secteur("Autres immobilisations",Poste.IMMOBILISATIONS),
        secteur("Achats",Poste.ACHATS),
        secteur("Déchets",Poste.DECHETS));
    static final String PREFIXE_MANUEL = "MANUELLE-";
    private static final int MAX_LIGNES_MANUELLES = 20;
    private static final BigDecimal MONTANT_MAX = new BigDecimal("10000000");
    private record Regle(String secteur, boolean directe, List<Poste> postes) {}
    // Seuls les postes non ambigus sont comparés directement ; les autres sont des hypothèses de périmètre.
    private static final List<Regle> REGLES = List.of(
        new Regle("Emissions fugitives",true,List.of(Poste.FUGITIVES)),
        new Regle("Déplacements domicile - travail",true,List.of(Poste.DOMICILE_TRAVAIL)),
        new Regle("Déchets",true,List.of(Poste.DECHETS)),
        new Regle("Déplacements internationaux",false,List.of(Poste.DEPLACEMENTS_PROFESSIONNELS,Poste.AUTRES_EMISSIONS_INDIRECTES)),
        new Regle("Autres déplacements France",false,List.of(Poste.DEPLACEMENTS_PROFESSIONNELS)),
        new Regle("Achats",false,List.of(Poste.ACHATS)),
        new Regle("Numérique",false,List.of(Poste.IMMOBILISATIONS,Poste.ACHATS)),
        new Regle("Bâtiments, mobilier et parkings",false,List.of(Poste.IMMOBILISATIONS)),
        new Regle("Autres immobilisations",false,List.of(Poste.IMMOBILISATIONS)),
        new Regle("Energie",false,List.of())); // Ventilation multi-scopes : indéterminable à partir d'un total sectoriel.

    // Contrat V2 conservé pour les anciens clients et décisions déjà journalisées.
    public record Option(Poste poste,BigDecimal avant,BigDecimal apres) {}
    public record Affectation(String secteur,Poste poste,String libelle,int scope,BigDecimal avant,BigDecimal apres,
                              BigDecimal delta,String justification) {}
    public record Hypothese(String id,String type,List<Affectation> affectations,BigDecimal variation,
                            BigDecimal totalApres,BigDecimal ecartRestant,String justification) {}
    public record Diagnostic(String secteur,BigDecimal montant,String constat) {}
    public record Proposition(BigDecimal totalSecteurs,BigDecimal totalScopes,BigDecimal ecart,
                              BigDecimal mobiliteInternationale,List<Option> options,String message,
                              List<Hypothese> hypotheses,List<Diagnostic> diagnostics,boolean limiteAtteinte) {
        public boolean isEligible() { return !hypotheses.isEmpty(); }
    }
    public record Decision(String action,Poste poste,BigDecimal montant,BigDecimal posteAvant,BigDecimal posteApres,
                           BigDecimal totalAvant,BigDecimal totalApres,String motif,String auteur,String date,
                           String hypotheseId,List<Affectation> affectations) {
        // Une décision V2 n'a pas ces deux dernières propriétés ; Jackson les initialise à null.
        public Decision(String action,Poste poste,BigDecimal montant,BigDecimal posteAvant,BigDecimal posteApres,
                        BigDecimal totalAvant,BigDecimal totalApres,String motif,String auteur,String date) {
            this(action,poste,montant,posteAvant,posteApres,totalAvant,totalApres,motif,auteur,date,null,null);
        }
    }

    private static boolean proches(BigDecimal a,BigDecimal b) {
        return a != null && b != null && a.subtract(b).abs().compareTo(TOLERANCE) <= 0;
    }
    private static BigDecimal valeur(JsonNode n) {
        return n != null && n.isNumber() ? n.decimalValue() : null;
    }
    private static BigDecimal zero(BigDecimal n) { return n == null ? BigDecimal.ZERO : n; }
    private static boolean nonNul(BigDecimal n) { return n != null && n.abs().compareTo(TOLERANCE)>0; }

    static Proposition proposer(JsonNode archive,DetailsSyntheseHistorique details) {
        BigDecimal global = valeur(archive.get("total"));
        JsonNode secteurs = archive.path("secteurs");
        BigDecimal mobilite = valeur(secteurs.get("Déplacements internationaux"));
        BigDecimal scopes = details == null ? null : details.valeurs().get("bilanCarboneTotalScope");
        BigDecimal ecart = global == null || scopes == null ? null : global.subtract(scopes);
        var options = new ArrayList<Option>(); var diagnostics = new ArrayList<Diagnostic>();
        var hypotheses = new ArrayList<Hypothese>(); var groupes = new ArrayList<List<Affectation>>();
        // Les données d'origine doivent être cohérentes à l'intérieur de chacun des deux tableaux.
        boolean secteurComplet = REGLES.stream().allMatch(r -> valeur(secteurs.get(r.secteur())) != null);
        BigDecimal sommeSecteurs = REGLES.stream().map(r -> zero(valeur(secteurs.get(r.secteur())))).reduce(BigDecimal.ZERO,BigDecimal::add);
        boolean fiable = details != null && secteurComplet && proches(global,sommeSecteurs) && proches(scopes,details.sommeScopes())
                && details.avertissements().stream().noneMatch(a -> !a.startsWith("Émissions évitées (hors bilan) : ")
                    && (a.startsWith("ACCUEIL!") || a.contains("libellé ambigu")));
        if (!fiable) {
            return new Proposition(global,scopes,ecart,mobilite,List.of(),
                "Analyse manuelle : un total ou des données source sont absents, ambigus ou incohérents.",List.of(),List.of(),false);
        }
        BigDecimal formation=details.valeurs().get(DetailsSyntheseHistorique.FORMATION_CONTINUE_OMISE);
        BigDecimal professionnel=details.valeurs().get(Poste.DEPLACEMENTS_PROFESSIONNELS.champ);
        if(formation!=null && formation.signum()>0 && proches(formation,ecart)
                && mobilite!=null && formation.compareTo(mobilite)<=0 && professionnel!=null && professionnel.signum()>=0){
            String preuve="ACCUEIL!C21 inclut MOB INTERNATIO!E131:H132 ; ACCUEIL!C52 s'arrête à G132. "
                    +"Les cellules H131 et H132 (formation continue) sont exclues du scope 3. Montants et totaux contrôlés.";
            Regle partielle=new Regle("Déplacements internationaux — formation continue",false,List.of(Poste.DEPLACEMENTS_PROFESSIONNELS));
            var a=affecter(partielle,Poste.DEPLACEMENTS_PROFESSIONNELS,professionnel,professionnel.add(formation),preuve);
            groupes.add(List.of(a));
            diagnostics.add(new Diagnostic(partielle.secteur(),formation,preuve));
        }
        for (Regle r : REGLES) {
            BigDecimal montant = valeur(secteurs.get(r.secteur()));
            var candidats = new ArrayList<Affectation>();
            if (r.directe()) {
                Poste poste = r.postes().get(0);
                BigDecimal avant = details.valeurs().get(poste.champ);
                BigDecimal delta = montant.subtract(zero(avant));
                if (montant.signum() >= 0 && nonNul(delta) && (avant == null || avant.signum()>=0)) {
                    String motif = avant == null ? "Poste non renseigné dans les scopes ; montant du secteur correspondant." :
                        delta.signum()>0 ? "Poste inférieur à son secteur de correspondance directe." :
                        "Poste supérieur à son secteur ; excès ou double comptage potentiel.";
                    candidats.add(affecter(r,poste,avant,montant,motif));
                    diagnostics.add(new Diagnostic(r.secteur(),delta,motif));
                }
            } else if (montant.signum()>0 && ecart.signum()>0) {
                // Un secteur partagé ne permet pas de déduire un écart partiel ou une ventilation.
                if (r.postes().isEmpty() && montant.compareTo(ecart.add(TOLERANCE))<=0)
                    diagnostics.add(new Diagnostic(r.secteur(),montant,"Ventilation entre plusieurs scopes nécessaire : analyse manuelle."));
                for (Poste poste : r.postes()) {
                    BigDecimal avant = details.valeurs().get(poste.champ);
                    if (avant == null || avant.signum()<0 || montant.compareTo(ecart.add(TOLERANCE))>0) continue;
                    // La valeur d'un poste partagé peut comprendre d'autres activités. Ne suggérer que le montant entier.
                    candidats.add(affecter(r,poste,avant,avant.add(montant),
                        "Hypothèse d'omission intégrale dans un poste partagé ; vérifier le périmètre et la ventilation."));
                }
                if (!candidats.isEmpty() && proches(montant,ecart))
                    diagnostics.add(new Diagnostic(r.secteur(),montant,"Correspondance numérique avec l'écart, à confirmer (poste partagé)."));
            }
            if (!candidats.isEmpty()) groupes.add(candidats);
        }
        // Les correspondances numériques sans affectation sûre restent visibles comme diagnostics.
        if (nonNul(ecart)) {
            var positifs=REGLES.stream().filter(r->valeur(secteurs.get(r.secteur())).signum()>0).toList();
            int affiches=0;
            for(int mask=1; mask<(1<<positifs.size()) && affiches<20; mask++) {
                var noms=new ArrayList<String>(); BigDecimal somme=BigDecimal.ZERO;
                for(int i=0;i<positifs.size();i++) if((mask & (1<<i))!=0) {
                    String nom=positifs.get(i).secteur(); noms.add(nom); somme=somme.add(valeur(secteurs.get(nom)));
                }
                if(proches(somme,ecart.abs())) {
                    diagnostics.add(new Diagnostic(String.join(" + ",noms),somme,
                        "Correspondance numérique "+(ecart.signum()>0?"avec le manque":"avec l'excès")+" ; ne prouve ni l'omission ni le doublon."));
                    affiches++;
                }
            }
        }
        boolean[] limite = {false};
        // Recherche bornée sur les dix secteurs : un candidat par secteur, les ajouts compatibles vers un même poste sont regroupés.
        chercher(groupes,0,new ArrayList<>(),EnumSet.noneOf(Poste.class),BigDecimal.ZERO,ecart,scopes,hypotheses,limite);
        hypotheses.sort(Comparator.comparingInt((Hypothese h)->h.affectations().size()).thenComparing(Hypothese::id));
        if(hypotheses.size()>MAX_HYPOTHESES) {
            limite[0]=true;
            hypotheses.subList(MAX_HYPOTHESES,hypotheses.size()).clear();
        }
        // Anciennes propositions V2, seulement lorsque le cas de mobilité est toujours admissible.
        for (Hypothese h : hypotheses) if (h.affectations().size()==1) {
            Affectation a=h.affectations().get(0);
            if (a.secteur().equals("Déplacements internationaux") && a.avant()!=null)
                options.add(new Option(a.poste(),a.avant(),a.apres()));
        }
        String message = hypotheses.isEmpty()
            ? (nonNul(ecart) ? "Écart inexpliqué : analyse manuelle nécessaire. Aucun montant arbitraire n'est proposé." :
                "Totaux concordants ; aucune reclassification démontrable avec les données disponibles.")
            : "Hypothèses de rapprochement : vérifiez le périmètre et les postes avant validation. Une égalité numérique ne prouve pas une omission.";
        return new Proposition(global,scopes,ecart,mobilite,List.copyOf(options),message,
            List.copyOf(hypotheses),List.copyOf(diagnostics),limite[0]);
    }
    private static Affectation affecter(Regle r,Poste p,BigDecimal avant,BigDecimal apres,String motif) {
        return new Affectation(r.secteur(),p,p.libelle,p.scope,avant,apres,apres.subtract(zero(avant)),motif);
    }
    private static void chercher(List<List<Affectation>> groupes,int index,List<Affectation> selection,
            Set<Poste> postes,BigDecimal variation,BigDecimal ecart,BigDecimal total,
            List<Hypothese> resultat,boolean[] limite) {
        if (index==groupes.size()) {
            if (selection.isEmpty() || !proches(variation,ecart)) return;
            // À écart nul, seuls les transferts compensés entre postes directs sont possibles.
            if (!nonNul(ecart) && (selection.size()<2 || nonNul(variation))) return;
            boolean positif=selection.stream().anyMatch(a->a.delta().signum()>0);
            boolean negatif=selection.stream().anyMatch(a->a.delta().signum()<0);
            String type=selection.size()==1 && selection.get(0).secteur().equals("Déplacements internationaux — formation continue")
                ? "OMISSION_FORMULE_VERIFIEE" : positif && negatif ? "TRANSFERT_OU_COMPENSATION" : negatif ? "EXCES_POTENTIEL" : selection.size()>1 ? "OMISSIONS_MULTIPLES" : "OMISSION_OU_ECART_PARTIEL";
            // Écriture unique par poste ; les montants des secteurs distincts ne se remplacent pas.
            var parPoste=new LinkedHashMap<Poste,Affectation>();
            for(Affectation a:selection) parPoste.merge(a.poste(),a,(x,y)->new Affectation(
                x.secteur()+" + "+y.secteur(),x.poste(),x.libelle(),x.scope(),x.avant(),x.apres().add(y.delta()),
                x.delta().add(y.delta()),"Omissions intégrales possibles de plusieurs secteurs dans ce poste partagé ; vérifier chaque secteur."));
            var rows=List.copyOf(parPoste.values());
            String cle=rows.stream().map(a->a.secteur()+"/"+a.poste()+"/"+a.delta().stripTrailingZeros().toPlainString()).reduce("",(a,b)->a+"|"+b);
            String id=UUID.nameUUIDFromBytes(cle.getBytes(StandardCharsets.UTF_8)).toString();
            resultat.add(new Hypothese(id,type,rows,variation,total.add(variation),ecart.subtract(variation),
                "Les valeurs proposées sont dérivées du classeur. Contrôler les données et l'absence de double comptage."));
            return;
        }
        // Explorer corrections simples et combinaisons ; partager un poste seulement pour des ajouts positifs compatibles.
        chercher(groupes,index+1,selection,postes,variation,ecart,total,resultat,limite);
        for (Affectation a : groupes.get(index)) {
            boolean nouveau=postes.add(a.poste());
            if (!nouveau && (a.delta().signum()<=0 || a.avant()==null ||
                selection.stream().filter(x->x.poste()==a.poste()).anyMatch(x->x.delta().signum()<=0 || !proches(x.avant(),a.avant())))) continue;
            selection.add(a);
            chercher(groupes,index+1,selection,postes,variation.add(a.delta()),ecart,total,resultat,limite);
            selection.remove(selection.size()-1); if(nouveau) postes.remove(a.poste());
        }
    }

    /** Une répartition manuelle n'a de sens que si les deux totaux sont lus et diffèrent. */
    public static boolean saisieManuellePossible(Proposition p) {
        return p.totalSecteurs()!=null && p.totalScopes()!=null && nonNul(p.ecart());
    }
    static Decision activerManuelle(Proposition p,DetailsSyntheseHistorique details,List<LigneManuelle> lignes,
                                    String motif,String auteur,String date) {
        if (!saisieManuellePossible(p) || details==null)
            throw new IllegalArgumentException("Totaux du classeur indisponibles ou concordants : aucune répartition à saisir.");
        if (lignes==null || lignes.isEmpty() || lignes.size()>MAX_LIGNES_MANUELLES)
            throw new IllegalArgumentException("Saisissez entre 1 et "+MAX_LIGNES_MANUELLES+" ligne(s) de répartition.");
        var courant=new EnumMap<Poste,BigDecimal>(Poste.class);
        var affectations=new ArrayList<Affectation>();
        BigDecimal variation=BigDecimal.ZERO;
        for (LigneManuelle l : lignes) {
            if (l==null || l.poste()==null || l.montant()==null || l.secteur()==null)
                throw new IllegalArgumentException("Chaque ligne demande un montant, un onglet et un poste.");
            var secteur=SECTEURS_MANUELS.stream().filter(x->x.secteur().equals(l.secteur())).findFirst()
                .orElseThrow(()->new IllegalArgumentException("Onglet inconnu : "+l.secteur()+"."));
            if (secteur.postes().stream().noneMatch(x->x.poste()==l.poste()))
                throw new IllegalArgumentException("Le poste « "+l.poste().libelle+" » ne correspond pas à l'onglet « "+l.secteur()+" ».");
            BigDecimal montant=l.montant().stripTrailingZeros();
            if (!nonNul(montant) || montant.abs().compareTo(MONTANT_MAX)>0 || montant.scale()>6)
                throw new IllegalArgumentException("Montant invalide pour « "+l.secteur()+" » (non nul, 6 décimales au plus).");
            BigDecimal origine=details.valeurs().get(l.poste().champ);
            BigDecimal avant=courant.containsKey(l.poste()) ? courant.get(l.poste()) : origine;
            BigDecimal apres=zero(avant).add(montant);
            if (apres.compareTo(TOLERANCE.negate())<0)
                throw new IllegalArgumentException("Le poste « "+l.poste().libelle+" » deviendrait négatif.");
            courant.put(l.poste(),apres);
            variation=variation.add(montant);
            affectations.add(new Affectation(l.secteur(),l.poste(),l.poste().libelle,l.poste().scope,avant,apres,montant,
                "Répartition manuelle : montant de l'onglet « "+l.secteur()+" » absent des scopes du classeur."));
        }
        // Partielle ou dépassant l'écart (oubli aussi côté secteurs), mais jamais un écart restant plus grand qu'au départ.
        BigDecimal ecart=p.ecart();
        if (ecart.subtract(variation).abs().compareTo(ecart.abs().add(TOLERANCE))>0)
            throw new IllegalArgumentException("La répartition saisie ("+variation.toPlainString()+" tCO₂e) agrandirait l'écart de "
                +ecart.setScale(2,java.math.RoundingMode.HALF_UP).toPlainString()+" tCO₂e au lieu de le réduire.");
        String cle=affectations.stream().map(a->a.secteur()+"/"+a.poste()+"/"+a.delta().toPlainString()).reduce("",(a,b)->a+"|"+b);
        String id=PREFIXE_MANUEL+UUID.nameUUIDFromBytes(cle.getBytes(StandardCharsets.UTF_8));
        Affectation unique=affectations.size()==1?affectations.get(0):null;
        return new Decision("VALIDER",unique==null?null:unique.poste(),variation,unique==null?null:unique.avant(),
            unique==null?null:unique.apres(),p.totalScopes(),p.totalScopes().add(variation),motif,auteur,date,id,List.copyOf(affectations));
    }
    private static boolean manuelle(Decision d) { return d.hypotheseId()!=null && d.hypotheseId().startsWith(PREFIXE_MANUEL); }
    private static void appliquerManuelle(SyntheseEGESResultatDto dto,Proposition p,Decision d) {
        var courant=new EnumMap<Poste,BigDecimal>(Poste.class);
        boolean valide=p.totalScopes()!=null && p.ecart()!=null && d.affectations()!=null && !d.affectations().isEmpty() && proches(d.totalAvant(),p.totalScopes())
            && d.montant()!=null && d.totalApres()!=null && proches(d.totalApres(),p.totalScopes().add(d.montant()));
        BigDecimal somme=BigDecimal.ZERO;
        if (valide) for (Affectation a : d.affectations()) {
            if (a.poste()==null || a.delta()==null || a.apres()==null) { valide=false; break; }
            BigDecimal attendu;
            if (courant.containsKey(a.poste())) attendu=courant.get(a.poste());
            else { Float v=a.poste().lire(dto); attendu=v==null?null:new BigDecimal(Float.toString(v)); }
            // Le classeur doit être celui de la décision : la valeur d'origine du poste est contrôlée.
            // Valeur relue en float dans la synthèse : tolérance relative pour les grands montants.
            if (!(attendu==null && a.avant()==null || attendu!=null && a.avant()!=null
                    && attendu.subtract(a.avant()).abs().compareTo(TOLERANCE.max(a.avant().abs().movePointLeft(6)))<=0) || !proches(a.apres(),zero(a.avant()).add(a.delta()))) { valide=false; break; }
            courant.put(a.poste(),a.apres());
            somme=somme.add(a.delta());
        }
        if (!valide || !proches(somme,d.montant())) {
            dto.ajouterAvertissementCalcul("Réconciliation historique incompatible avec le classeur : correction non appliquée.");
            return;
        }
        courant.forEach((poste,v)->poste.appliquer(dto,v.floatValue()));
        dto.setBilanCarboneTotalScope(d.totalApres().floatValue());
        dto.retirerAvertissementEcartScopesHistorique();
        BigDecimal reste=p.ecart().subtract(d.montant());
        if (nonNul(reste)) dto.ajouterAvertissementCalcul("Bilan historique : écart secteur/scopes restant de "
            +reste.abs().setScale(2,java.math.RoundingMode.HALF_UP).toPlainString()+" tCO₂e après répartition manuelle partielle (écart d'origine "
            +p.ecart().abs().setScale(2,java.math.RoundingMode.HALF_UP).toPlainString()+" tCO₂e).");
        dto.setNoteReconciliationScopes("Scopes historiques réconciliés manuellement : "+d.affectations().stream()
            .map(a->a.secteur()+" → "+a.libelle()+" (scope "+a.scope()+", "+a.delta().stripTrailingZeros().toPlainString()+" tCO₂e)")
            .reduce((a,b)->a+" ; "+b).orElse("")+". Total source : "+p.totalScopes().setScale(2,java.math.RoundingMode.HALF_UP)
            +" tCO₂e"+(nonNul(reste)?", écart restant : "+reste.setScale(2,java.math.RoundingMode.HALF_UP).toPlainString()+" tCO₂e":"")
            +". Décision du "+d.date()+" : "+d.motif()+". Classeur original conservé.");
    }

    static Decision activer(Proposition p,String hypotheseId,String motif,String auteur,String date) {
        Hypothese h=p.hypotheses().stream().filter(x->x.id().equals(hypotheseId)).findFirst()
            .orElseThrow(()->new IllegalArgumentException("Hypothèse non disponible pour ce bilan."));
        Affectation a=h.affectations().size()==1?h.affectations().get(0):null;
        return new Decision("VALIDER",a==null?null:a.poste(),h.variation(),a==null?null:a.avant(),a==null?null:a.apres(),
            p.totalScopes(),h.totalApres(),motif,auteur,date,h.id(),h.affectations());
    }
    static Decision activer(Proposition p,Poste poste,String motif,String auteur,String date) {
        // Compatibilité V2 : la requête ancienne ne peut désigner que l'ancienne proposition de mobilité.
        var h=p.hypotheses().stream().filter(x->x.affectations().size()==1 &&
            x.affectations().get(0).secteur().equals("Déplacements internationaux") && x.affectations().get(0).poste()==poste)
            .findFirst().orElseThrow(()->new IllegalArgumentException("Affectation non disponible pour ce bilan."));
        return activer(p,h.id(),motif,auteur,date);
    }
    static Decision active(List<Decision> journal) {
        if (journal.isEmpty()) return null;
        Decision d=journal.get(journal.size()-1);
        return "VALIDER".equals(d.action())?d:null;
    }
    static Decision refuser(Proposition p,String id,String motif,String auteur,String date) {
        Hypothese h=id==null?null:p.hypotheses().stream().filter(x->x.id().equals(id)).findFirst()
            .orElseThrow(()->new IllegalArgumentException("Hypothèse non disponible."));
        return new Decision("REFUSER",null,BigDecimal.ZERO,null,null,p.totalScopes(),p.totalScopes(),motif,auteur,date,id,
            h==null?List.of():h.affectations());
    }
    static Decision annuler(Decision d,String motif,String auteur,String date) {
        return new Decision("ANNULER",d.poste(),d.montant(),d.posteApres(),d.posteAvant(),d.totalApres(),d.totalAvant(),
            motif,auteur,date,d.hypotheseId(),d.affectations()==null?null:d.affectations().stream()
                .map(a->new Affectation(a.secteur(),a.poste(),a.libelle(),a.scope(),a.apres(),a.avant(),a.delta().negate(),"Retour aux valeurs originales.")).toList());
    }
    static void appliquer(SyntheseEGESResultatDto dto,Proposition p,Decision d) {
        if (d==null) return;
        if (manuelle(d)) { appliquerManuelle(dto,p,d); return; }
        Hypothese h=p.hypotheses().stream().filter(x-> d.hypotheseId()!=null ? x.id().equals(d.hypotheseId()) :
            x.affectations().size()==1 && x.affectations().get(0).secteur().equals("Déplacements internationaux") &&
            x.affectations().get(0).poste()==d.poste()).findFirst().orElse(null);
        // Les anciens journaux n'ont pas de liste d'affectations. Vérifier leurs valeurs historiques.
        boolean lignesValides=h!=null && (d.hypotheseId()!=null ?
            d.affectations()!=null && memesAffectations(d.affectations(),h.affectations()) :
            proches(d.posteAvant(),h.affectations().get(0).avant()) && proches(d.posteApres(),h.affectations().get(0).apres()));
        if (!lignesValides || !proches(d.montant(),h.variation()) || !proches(d.totalAvant(),p.totalScopes()) || !proches(d.totalApres(),h.totalApres())) {
            dto.ajouterAvertissementCalcul("Réconciliation historique incompatible avec le classeur : correction non appliquée.");
            return;
        }
        for(Affectation a:h.affectations()) a.poste().appliquer(dto,a.apres().floatValue());
        dto.setBilanCarboneTotalScope(h.totalApres().floatValue());
        if (!nonNul(h.ecartRestant())) dto.retirerAvertissementEcartScopesHistorique();
        dto.setNoteReconciliationScopes("Scopes historiques réconciliés : "+h.affectations().stream()
            .map(a->a.secteur()+" → "+a.libelle()+" (scope "+a.scope()+", "+a.delta().stripTrailingZeros().toPlainString()+" tCO₂e)")
            .reduce((a,b)->a+" ; "+b).orElse("")+". Total source : "+p.totalScopes().setScale(2,java.math.RoundingMode.HALF_UP)
            +" tCO₂e. Décision du "+d.date()+". Classeur original conservé.");
    }
    private static boolean memesAffectations(List<Affectation> a,List<Affectation> b) {
        if(a.size()!=b.size()) return false;
        for(int i=0;i<a.size();i++) {
            Affectation x=a.get(i),y=b.get(i);
            if(x.poste()!=y.poste() || !Objects.equals(x.secteur(),y.secteur()) ||
                !(x.avant()==null && y.avant()==null || proches(x.avant(),y.avant())) ||
                !proches(x.apres(),y.apres()) || !proches(x.delta(),y.delta())) return false;
        }
        return true;
    }
}

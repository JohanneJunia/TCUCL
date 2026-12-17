package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;
import tcucl.back_tcucl.entity.facteurEmission.FacteurEmission;
import tcucl.back_tcucl.dto.SyntheseEGESResultatDto.FacteurManquant;

/** Aucune écriture dans le référentiel global. Contexte synchrone, limité au recalcul d'une archive. */
public final class FacteursRecalculHistorique implements AutoCloseable {
    public record Facteur(int annee,String categorie,String type,String unite,BigDecimal valeur,String source) {}
    public record Decision(Facteur facteur,String auteur,String date,String motif,boolean prioritaire) {
        public Decision(Facteur facteur,String auteur,String date,String motif) {
            this(facteur,auteur,date,motif,false);
        }
    }
    public record Proposition(String id,FacteurManquant demande,Facteur facteur,String constat) {}
    private static final ThreadLocal<FacteursRecalculHistorique> ACTUEL=new ThreadLocal<>();
    private final FacteursRecalculHistorique precedent;
    private final int annee;
    private final List<Decision> decisions;
    private FacteursRecalculHistorique(int annee,List<Decision> decisions) {
        this.annee=annee;this.decisions=List.copyOf(decisions);precedent=ACTUEL.get();ACTUEL.set(this);
    }
    public static FacteursRecalculHistorique ouvrir(int annee,List<Decision> decisions) {
        return new FacteursRecalculHistorique(annee,decisions);
    }
    @Override public void close() { if(precedent==null) ACTUEL.remove(); else ACTUEL.set(precedent); }
    private static String cle(String s) {return LecteurBilan.cle(Objects.toString(s,""));}
    private static boolean egal(String a,String b) {return cle(a).equals(cle(b));}
    private static boolean correspond(Facteur f,int annee,String categorie,String type,String unite) {
        return f.annee()==annee && egal(f.categorie(),categorie) && egal(f.type(),type) &&
            (unite==null || egal(f.unite(),unite));
    }
    public static FacteurEmission secours(int annee,String categorie,String type,String unite) {
        return chercher(annee,categorie,type,unite,false);
    }
    public static FacteurEmission prioritaire(int annee,String categorie,String type,String unite) {
        return chercher(annee,categorie,type,unite,true);
    }
    private static FacteurEmission chercher(int annee,String categorie,String type,String unite,boolean prioritaire) {
        var c=ACTUEL.get();
        if(c==null || c.annee!=annee) return null;
        var candidats=c.decisions.stream().filter(d -> !prioritaire || d.prioritaire()).map(Decision::facteur).filter(f->correspond(f,annee,categorie,type,unite)).toList();
        var f=unique(candidats);
        if(f==null) return null;
        var out=new FacteurEmission();out.setCategorie(categorie);out.setType(type);out.setUnite(f.unite());
        out.setAnneeValidite(annee);out.setFacteurEmission(f.valeur().floatValue());return out;
    }
    private static Facteur unique(List<Facteur> candidats) {
        if(candidats.isEmpty())return null;
        Facteur f=candidats.get(0);
        return candidats.stream().allMatch(x->egal(x.unite(),f.unite()) && x.valeur().compareTo(f.valeur())==0)?f:null;
    }
    static boolean memeCle(Facteur a,Facteur b) {
        return a.annee()==b.annee() && egal(a.categorie(),b.categorie()) && egal(a.type(),b.type()) && egal(a.unite(),b.unite());
    }
    private static boolean valide(BigDecimal n) {return n!=null && n.signum()>=0 && Float.isFinite(n.floatValue());}
    /** Seules les lignes d’activité dont le résultat est reproductible sont prioritaires. */
    static List<Facteur> verifies(LecteurBilan.Bilan bilan) {
        var candidats=new ArrayList<Facteur>();
        lireMobiliteInternationale(bilan,candidats);
        lireMobiliteFrance(bilan,candidats);
        lireAchats(bilan,candidats);
        lireNumerique(bilan,candidats);
        var dechets=cellules(bilan,"DECHETS");
        var energie=cellules(bilan,"ENERGIE");
        var autres=new ArrayList<Facteur>();
        lireDechets(bilan,autres);
        lireEnergie(bilan,autres);
        for(var f:autres) {
            String cellule=f.source().split("!")[1];
            String ligne=cellule.substring(1);
            if(f.source().startsWith("DECHETS!")) {
                String resultat=(cellule.startsWith("D")?"F":"G")+ligne;
                if(verifierFacteurAchat(dechets,"B"+ligne,cellule,resultat,true)) candidats.add(f);
            } else if(verifierFacteurAchat(energie,"D10","G10","I10",true)) candidats.add(f);
        }
        var groupes=candidats.stream().collect(Collectors.groupingBy(
            f -> List.of(cle(f.categorie()),cle(f.type()),cle(f.unite())),
            LinkedHashMap::new,Collectors.toList()));
        return groupes.values().stream().map(FacteursRecalculHistorique::unique)
            .filter(Objects::nonNull).filter(f -> f.valeur().signum()>0).toList();
    }

    /** Tous les facteurs lisibles du classeur : feuille FACTEURS EMISSION et colonnes facteur des onglets d'activité. */
    static List<Facteur> candidats(LecteurBilan.Bilan bilan) {
        var candidats=new ArrayList<Facteur>(feuille(bilan));
        lireEnergie(bilan,candidats);
        lireNumerique(bilan,candidats);
        lireMobiliteFrance(bilan,candidats);
        lireMobiliteInternationale(bilan,candidats);
        lireAchats(bilan,candidats);
        lireDechets(bilan,candidats);
        lireEntretien(bilan,candidats);
        lireMobilier(bilan,candidats);
        return candidats;
    }
    static List<Proposition> proposer(LecteurBilan.Bilan bilan,Collection<FacteurManquant> manquants) {
        var candidats=candidats(bilan);
        var resultats=new ArrayList<Proposition>();
        for(var m:manquants) {
            var matches=candidats.stream().filter(f->correspond(f,m.annee(),m.categorie(),m.type(),m.unite())).toList();
            var f=unique(matches);
            String id=UUID.nameUUIDFromBytes((m.annee()+"|"+m.categorie()+"|"+m.type()+"|"+m.unite()).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            resultats.add(new Proposition(id,m,f,f!=null?"Correspondance du classeur à contrôler avant validation.":
                matches.isEmpty()?"Aucune correspondance fiable (catégorie, traitement ou unité) : compléter manuellement.":"Plusieurs facteurs ou unités incompatibles : analyse manuelle."));
        }
        return List.copyOf(resultats);
    }
    /**
     * Facteurs lisibles de la feuille FACTEURS EMISSION, rattachés à une catégorie de l'application.
     * Une unité vide (non affichée dans le classeur) ne correspond qu'aux recherches sans unité.
     */
    static List<Facteur> feuille(LecteurBilan.Bilan bilan) {
        var out=new ArrayList<Facteur>();
        for(var f:bilan.facteurs())
            if(valide(f.valeur()) && LecteurBilan.categorie(f.categorie())!=null && !cle(f.type()).isBlank())
                out.add(new Facteur(bilan.annee(),LecteurBilan.categorie(f.categorie()),f.type(),Objects.toString(f.unite(),""),
                    f.valeur(),"FACTEURS EMISSION!"+f.adresse()));
        return out;
    }
    /**
     * Facteurs du classeur utilisables sans arbitrage : une seule valeur pour la clé
     * (catégorie, type, unité), toutes sources du classeur confondues. Les doublons
     * contradictoires (ex. un fluide listé deux fois avec deux PRG) restent manuels.
     */
    static List<Facteur> sansAmbiguite(LecteurBilan.Bilan bilan) {
        var lus=candidats(bilan);
        var parCle=lus.stream().collect(Collectors.groupingBy(f -> List.of(cle(f.categorie()),cle(f.type()),cle(f.unite())),
            LinkedHashMap::new,Collectors.toList()));
        return parCle.values().stream().map(FacteursRecalculHistorique::unique).filter(Objects::nonNull).toList();
    }
    private static Map<String,Object> cellules(LecteurBilan.Bilan b,String feuille) {
        return b.postes().stream().filter(p->p.nom().equals(feuille)).findFirst().map(p->p.cellules().stream()
            .collect(Collectors.toMap(LecteurBilan.Cellule::adresse,LecteurBilan.Cellule::valeur,(a,x)->a))).orElse(Map.of());
    }
    private static boolean texte(Map<String,Object> c,String adresse,String attendu) {return egal(Objects.toString(c.get(adresse),""),attendu);}
    private static void ajouter(List<Facteur> out,int annee,Map<String,Object> c,String adresse,String categorie,String type,String unite,String feuille) {
        Object v=c.get(adresse); if(v==null)return;
        try {var n=LecteurBilan.nombre(v);if(valide(n))out.add(new Facteur(annee,categorie,type,unite,n,feuille+"!"+adresse));}
        catch(RuntimeException ignored) { /* une cellule illisible ne crée pas un facteur */ }
    }
    private static void lireNumerique(LecteurBilan.Bilan b,List<Facteur> out){
        var c=cellules(b,"NUMERIQUE");
        var offset=FormatHistorique.decalage(c,FormatHistorique.NUMERIQUE);
        if(offset.isEmpty())return;
        for(int r=9+offset.getAsInt();r<=28+offset.getAsInt();r++){
            Object e=c.get("E"+r);
            if(e!=null&&!(e instanceof String t&&t.isBlank()))continue;
            for(var type:tcucl.back_tcucl.entity.onglet.numerique.enums.EnumNumerique_Equipement.values())
                if(ImportListesHistoriques.facteurNumeriqueVerifie(c,r,type))
                    ajouter(out,b.annee(),c,"F"+r,"NUMERIQUE",type.getLibelle(),
                        type==tcucl.back_tcucl.entity.onglet.numerique.enums.EnumNumerique_Equipement.AUTRE_NUMERIQUE_EN_EUROS?
                        "kgCO2e/€":"kgCO2e/produit","NUMERIQUE");
        }
    }
    private static void lireEnergie(LecteurBilan.Bilan b,List<Facteur> out) {
        var c=cellules(b,"ENERGIE");
        if(!texte(c,"D6","En MWh PCS")||!texte(c,"G6","Facteur d'émission (kgCO2e/UF)")||
            !texte(c,"A10","Consommation de Réseau de chaleur urbain")||!(c.get("D10") instanceof BigDecimal n)||!valide(n))return;
        var type=switch(cle(Objects.toString(c.get("B10"),""))) {
            case "LILLE" -> "Réseau de chaleur Lille";
            case "LAMBERSART" -> "Réseau de chaleur Lambersart";
            case "LOMME - CAPINGHEM" -> "Réseau de chaleur Lomme - Capinghem";
            case "ROUBAIX" -> "Réseau de chaleur Roubaix";
            default -> null;
        };
        if(type!=null)ajouter(out,b.annee(),c,"G10","ENERGIE",type,"kgCO2e/MWh PCS","ENERGIE");
    }
    // Le modèle identifié exprime les distances en km et les résultats I/J en tCO2e.
    // En l'absence d'unité dans FACTEURS EMISSION, contrôler les deux résultats enregistrés.
    private static void lireMobiliteFrance(LecteurBilan.Bilan b,List<Facteur> out) {
        var c=cellules(b,"AUTRE MOB FR");
        if(!texte(c,"E8","Distance totale (A/R)")||!texte(c,"G8","Distance totale (A/R)")||
            !texte(c,"H8","Facteur d'émission")||!texte(c,"K8","EGES total (TCO2e)"))return;
        String[] labels={"Voiture thermique","Voiture électrique","Avion","France - train régional","France - train grandes lignes","Autocar"};
        String[] types={"Voiture thermique","Voiture électrique","Avion Frrance","Train France - train régional","Train France - train grandes lignes","Autocar"};
        for(int i=0;i<labels.length;i++){
            int r=i+9;
            if(!texte(c,"A"+r,labels[i])||!texte(c,"C"+r,"France")||!(c.get("H"+r) instanceof BigDecimal f)||!valide(f))continue;
            BigDecimal e=c.get("E"+r) instanceof BigDecimal n?n:c.get("E"+r)==null?BigDecimal.ZERO:null;
            BigDecimal g=c.get("G"+r) instanceof BigDecimal n?n:c.get("G"+r)==null?BigDecimal.ZERO:null;
            if(!valide(e)||!valide(g)||e.add(g).signum()==0)continue;
            if(!(c.get("I"+r) instanceof BigDecimal a)||!(c.get("J"+r) instanceof BigDecimal z))continue;
            if(e.multiply(f).movePointLeft(3).subtract(a).abs().compareTo(new BigDecimal("0.00001"))>0||
               g.multiply(f).movePointLeft(3).subtract(z).abs().compareTo(new BigDecimal("0.00001"))>0)continue;
            ajouter(out,b.annee(),c,"H"+r,i<2?"MOBILITE LONGUE DISTANCE":"MOBILITE LONGUE DISTANCE - Train en distance",
                types[i],"kgCO2e/passager.km","AUTRE MOB FR");
        }
    }
    // Deux versions du modèle : avant et après ajout de la formation continue.
    // Les facteurs sont en kgCO2e par passager et aller simple ; le total Excel est en tonnes A/R.
    private static void lireMobiliteInternationale(LecteurBilan.Bilan b,List<Facteur> out) {
        var c=cellules(b,"MOB INTERNATIO");
        var decalage=FormatHistorique.decalage(c,FormatHistorique.MOBILITE);
        if(decalage.isEmpty())return;
        int d=decalage.getAsInt();
        boolean formation=texte(c,"I"+(6+d),"Formation continue / exec")&&texte(c,"I"+(7+d),"Avion")&&texte(c,"J"+(7+d),"Train");
        int fin=formation?8:6;
        char avion=formation?'L':'J', trainees=(char)(avion+1), train=(char)(avion+2),
            total=(char)(avion+4), totalTrainees=(char)(avion+5);
        if(!texte(c,avion+Integer.toString(6+d),"EGES moyen avion")||!texte(c,trainees+Integer.toString(6+d),"EGES moyen avion trainées")||
            !texte(c,train+Integer.toString(6+d),"EGES moyen train nombre")||!texte(c,total+Integer.toString(6+d),"EGES total")||
            !texte(c,totalTrainees+Integer.toString(6+d),"EGES total avec trainées de condensation"))return;
        var pays=tcucl.back_tcucl.entity.onglet.mobInternationale.enums.EnumMobInternationale_Pays.values();
        String dist=null;
        for(char col='I';col<='M';col++)
            if(cle(Objects.toString(c.get(""+col+(6+d)),"")).startsWith("DISTANCE MOYENNE")){dist=""+col;break;}
        final String colDistance=dist;
        java.util.function.IntFunction<tcucl.back_tcucl.entity.onglet.mobInternationale.enums.EnumMobInternationale_Pays> paysLigne=
            k->FormatHistorique.pays(c.get("B"+k),colDistance==null?null:c.get(colDistance+k));
        for(int r=9+d;r<=124+d;r++){
            var p=paysLigne.apply(r);
            if(p==null)continue;
            int doublons=0;
            for(int k=9+d;k<=124+d;k++)if(paysLigne.apply(k)==p)doublons++;
            if(doublons!=1)continue;
            BigDecimal a=BigDecimal.ZERO,t=BigDecimal.ZERO;boolean ok=true;
            for(int j=0;j<fin;j++){
                Object v=c.get(""+(char)('C'+j)+r);
                if(v==null)continue;
                if(!(v instanceof BigDecimal n)||!valide(n)||n.stripTrailingZeros().scale()>0||
                    n.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE))>0){ok=false;break;}
                if(j%2==0)a=a.add(n);else t=t.add(n);
            }
            if(!ok||a.add(t).signum()==0||t.signum()>0&&!Boolean.TRUE.equals(p.getIsAccessibleEnTrain()))continue;
            BigDecimal fa=a.signum()==0?BigDecimal.ZERO:c.get(""+avion+r) instanceof BigDecimal n?n:null;
            BigDecimal ft=t.signum()==0?BigDecimal.ZERO:c.get(""+train+r) instanceof BigDecimal n?n:null;
            BigDecimal ftr=a.signum()==0?BigDecimal.ZERO:c.get(""+trainees+r) instanceof BigDecimal n?n:null;
            if(!valide(fa)||!valide(ft)||!valide(ftr))continue;
            BigDecimal coefficient=Set.of("BELGIQUE","LUXEMBOURG","MONACO","PAYS_BAS").contains(p.name())?BigDecimal.ONE:new BigDecimal("1.7");
            if(!proche(ftr,fa.multiply(coefficient)))continue;
            if(!(c.get(""+total+r) instanceof BigDecimal brut)||!(c.get(""+totalTrainees+r) instanceof BigDecimal avec))continue;
            BigDecimal versTonnes=new BigDecimal("0.002");
            if(!proche(brut,a.multiply(fa).add(t.multiply(ft)).multiply(versTonnes))||
               !proche(avec,a.multiply(ftr).add(t.multiply(ft)).multiply(versTonnes)))continue;
            if(a.signum()>0)ajouter(out,b.annee(),c,""+avion+r,"MOBILITE LONGUE DISTANCE - Avion",p.getLibelle(),"kgCO2e/passager/aller simple","MOB INTERNATIO");
            if(t.signum()>0)ajouter(out,b.annee(),c,""+train+r,"MOBILITE LONGUE DISTANCE - Train en nombre",p.getLibelle(),"kgCO2e/passager/aller simple","MOB INTERNATIO");
        }
    }
    private static boolean proche(BigDecimal a,BigDecimal b) {
        return a.subtract(b).abs().compareTo(new BigDecimal("0.00001"))<=0;
    }
    private static void lireAchats(LecteurBilan.Bilan b,List<Facteur> out){
        var c=cellules(b,"ACHATS");
        if(!texte(c,"A20","Total - poste achats")||!texte(c,"D4","Quantité en €")||
            !texte(c,"E4","Facteur d'émissions (kgCO2e/kgproduit ou par euro)")||!texte(c,"F4","Emissions GES (TCO2e/an)"))return;
        String[] types={"Services (imprimerie, publicité, architecture et ingénierie, maintenance multi-technique des bâtiments)",
            "Service/Enseignement","Service/Produits informatiques, électroniques et optiques","Service/Réparation et installation de machines et d'équipements",
            "Service/Transport terrestre","Service / \"hébergement et restauration\"","Service de télécommunications"};
        for(int j=0;j<types.length;j++){
            int r=13+j;
            if(!texte(c,"A"+r,types[j])&&!(j==0&&texte(c,"A"+r,"Services (imprimerie, publicité, architecture et ingénierie, maintenance multi-technique des bâtimen")))continue;
            if(verifierFacteurAchat(c,"D"+r,"E"+r,"F"+r,true))
                ajouter(out,b.annee(),c,"E"+r,"ACHATS CONSOMMABLES",types[j],"kgCO2e/€","ACHATS");
        }
        if(!texte(c,"B61","Poids en tonnes")||!texte(c,"E61","Facteur d'émissions (kgCO2e/kg)"))return;
        String[] aliments={"Bœuf/agneau / mouton","Poulet","Café","Chocolat","Beurre","Viandes - moyenne","Produits sucrés - moyenne","Poissons - moyenne","Fromages - moyenne","Oléagineux - moyenne","Matières grasses - moyenne","Boissons - moyenne","Œufs","Céréales - moyenne","Légumes - moyenne","Fruits - moyenne","Légumineuse - moyenne"};
        for(int j=0;j<aliments.length;j++){
            int r=62+j;
            if(texte(c,"A"+r,aliments[j])&&verifierFacteurAchat(c,"B"+r,"E"+r,"C"+r,false))
                ajouter(out,b.annee(),c,"E"+r,"RESTAURATION - METHODE DETAILLEE",aliments[j],"kgCO2e/kg","ACHATS");
        }
    }
    private static boolean verifierFacteurAchat(Map<String,Object> c,String q,String f,String resultat,boolean euros){
        if(!(c.get(q) instanceof BigDecimal n)||n.signum()<=0||!(c.get(f) instanceof BigDecimal facteur)||!valide(facteur)||
            !(c.get(resultat) instanceof BigDecimal emissions)||!valide(emissions))return false;
        BigDecimal calcul=n.multiply(facteur);
        return proche(euros?calcul.movePointLeft(3):calcul,emissions);
    }
    private static void lireDechets(LecteurBilan.Bilan b,List<Facteur> out) {
        var c=cellules(b,"DECHETS");
        if(!texte(c,"D4","Facteur d'émissions (kgCO2e/tonne)") || !texte(c,"E4","Emissions évitées (kgCO2e/tonnes)"))return;
        String[] noms={"Ordures ménagères","Cartons","Verre","Métaux","Textile"};
        for(int i=0;i<noms.length;i++) {
            int r=i+5;if(!texte(c,"A"+r,noms[i]))continue;
            String type=Objects.toString(c.get("C"+r),"");
            // Les types 'Defaut' du modèle ne codent qu'un traitement : ne pas mélanger les traitements.
            if(i==0) {if(!egal(type,"Incinération"))continue;type="Defaut";}
            else if(i==4) {if(!egal(type,"Recyclage"))continue;type="Defaut";}
            else if(!List.of("Recyclage","Incinération","Enfouissement").stream().anyMatch(t->egal(t,Objects.toString(c.get("C"+r),""))))continue;
            ajouter(out,b.annee(),c,"D"+r,noms[i],type,"produit","DECHETS");
            ajouter(out,b.annee(),c,"E"+r,noms[i],type,"evite","DECHETS");
        }
    }
    private static void lireMobilier(LecteurBilan.Bilan b,List<Facteur> out){
        var c=cellules(b,"BATIMENTS");
        if(!texte(c,"G44","Emissions GES (TCO2e/an)")||!texte(c,"B44","Nombre")||!texte(c,"D44","Durée d'amortissement"))return;
        for(int r=45;r<=72;r++){
            if(texte(c,"E"+r,"Oui")||!ImportPatrimoine.facteurMobilierVerifie(c,r))continue;
            String nom=Objects.toString(c.get("A"+r),"");
            var type=Arrays.stream(tcucl.back_tcucl.entity.onglet.batiment.enums.EnumBatiment_Mobilier.values()).filter(e->egal(nom,e.getLibelle())).findFirst().orElse(null);
            if(type==null)continue;
            boolean poids=c.get("C"+r) instanceof BigDecimal n&&n.signum()>0;
            String unite=poids?"kgCO2e/kg produit":type.name().endsWith("EUROS")?"kgCO2e/€":type.name().endsWith("TONNES")?"kgCO2e/tonnes":"kgCO2e/produit";
            ajouter(out,b.annee(),c,(poids?"N":"L")+r,"MOBILIER",type.getLibelle(),unite,"BATIMENTS");
        }
    }
    private static void lireEntretien(LecteurBilan.Bilan b,List<Facteur> out) {
        var c=cellules(b,"BATIMENTS");
        if(!texte(c,"B24","Type de travaux") || !texte(c,"F24","Type de bâtiment") ||
            !texte(c,"L24","Facteur d'émissions (kgCO2e/m²)"))return;
        // Ne déduire que les couples exacts effectivement renseignés ; aucune extrapolation d'un type de bâtiment.
        for(int r=25;r<=33;r++) {
            String type=Objects.toString(c.get("F"+r),"");
            String travaux=Objects.toString(c.get("B"+r),"");
            if(!List.of("Bureaux","Enseignement","Equip sportif","Hôpital","Logement collectif","Restauration","Autre").stream().anyMatch(x->egal(x,type)))continue;
            String normal=cle(travaux).replaceAll("[^A-Z0-9]","");
            var enumTravaux=Arrays.stream(tcucl.back_tcucl.entity.onglet.batiment.enums.EnumBatiment_TypeTravaux.values())
                .filter(t->cle(t.name()).replaceAll("[^A-Z0-9]","").equals(normal)).findFirst();
            if(enumTravaux.isEmpty())continue;
            ajouter(out,b.annee(),c,"L"+r,"ENTRETIEN - "+type,enumTravaux.get().name(),"kgCO2e/m²","BATIMENTS");
        }
    }
}

package tcucl.back_tcucl.historique;

import java.math.BigDecimal;
import java.util.*;

/** Diagnostic indépendant du calcul métier : aucune écriture ni activation de source. */
final class DiagnosticEcartsHistorique {
    private static final BigDecimal TOL=new BigDecimal("0.00001");
    record Contribution(String secteur,String source,String constat,BigDecimal variation) {}
    record BilanEcart(String secteur,BigDecimal variationExpliquee,BigDecimal residuel,boolean expliqueNumeriquement) {}
    static List<Contribution> analyser(LecteurBilan.Bilan b,List<String> anomalies){
        var out=new ArrayList<Contribution>();
        if(b==null)return out;
        fugitives(b,anomalies,out);
        achats(b,anomalies,out);
        batiments(b,anomalies,out);
        destinationsInconnues(b,anomalies,out);
        dechets(b,anomalies,out);
        ancienModele(b,anomalies,out);
        return List.copyOf(out);
    }
    private static Map<String,Object> cellules(LecteurBilan.Bilan b,String feuille){
        var m=new HashMap<String,Object>();
        b.postes().stream().filter(p->p.nom().equals(feuille)).forEach(p->p.cellules().forEach(c->m.put(c.adresse(),c.valeur())));
        return m;
    }
    private static BigDecimal n(Map<String,Object> m,String k){
        return m.get(k) instanceof BigDecimal v && Double.isFinite(v.doubleValue())?v:null;
    }
    private static int anneeDe(Object o){
        if(o instanceof BigDecimal a)return a.intValue();
        if(o instanceof String t&&t.matches("\\d{4}-.*"))return Integer.parseInt(t.substring(0,4));
        return Integer.MIN_VALUE;
    }
    private static boolean positif(BigDecimal v){return v!=null&&v.signum()>=0;}
    private static boolean proche(BigDecimal a,BigDecimal b){return a!=null&&b!=null&&a.subtract(b).abs().compareTo(TOL)<=0;}
    private static String fmt(BigDecimal v){return FormatHistorique.nombre(v.setScale(6,java.math.RoundingMode.HALF_UP).stripTrailingZeros());}
    // Les unités non répétées sont héritées uniquement dans un bloc contigu, identifié et à unité explicite.
    private record Facteur(String adresse,BigDecimal valeur) {}
    private static Facteur facteurFluide(Map<String,Object> f,Object fluide){
        if(!(fluide instanceof String nom)||nom.isBlank())return null;
        var ancres=f.entrySet().stream().filter(e->e.getKey().matches("A[1-9][0-9]*")&&FormatHistorique.texte(e.getValue(),"EMISSIONS FUGITIVES"))
            .map(e->Integer.parseInt(e.getKey().substring(1))).toList();
        if(ancres.size()!=1)return null;
        int debut=ancres.get(0)+1;
        if(!FormatHistorique.texte(f.get("C"+debut),"kgCO2e/kg de fuite fluide"))return null;
        var candidats=new ArrayList<Facteur>();
        for(int r=debut;r<=debut+300;r++){
            Object lib=f.get("A"+r),u=f.get("C"+r);BigDecimal v=n(f,"B"+r);
            if(!(lib instanceof String)||!positif(v))break;
            if(u!=null&&!FormatHistorique.texte(u,"kgCO2e/kg de fuite fluide"))break;
            if(FormatHistorique.texte(lib,nom))candidats.add(new Facteur("FACTEURS EMISSION!B"+r,v));
        }
        return candidats.size()==1&&candidats.get(0).valeur().signum()>0?candidats.get(0):null;
    }
    private static void fugitives(LecteurBilan.Bilan b,List<String> anomalies,List<Contribution> out){
        String secteur="Emissions fugitives";
        var f=cellules(b,"EMISSIONS FUGITIVES");var ref=cellules(b,"FACTEURS EMISSION");
        var d=FormatHistorique.decalage(f,Map.of("B6","Description machine","C6","Type de fluide",
            "D6","Facteur d'émission (kgCO2e/kg)","E6","Quantité fluides (en kg)","F6","Taux de fuite connu ?",
            "G6","Taux de fuite réel","I6","Taux de fuite théorique","J6","Fuite (en kg)","K6","Emissions GES (TCO2e)"));
        if(d.isEmpty())return;
        for(int r=7+d.getAsInt();r<=26+d.getAsInt();r++){
            if(!(f.get("B"+r) instanceof String s)||s.isBlank())continue;
            BigDecimal q=n(f,"E"+r),j=n(f,"J"+r),k=n(f,"K"+r),fe=n(f,"D"+r);
            if(!positif(q)||!positif(j))continue;
            boolean connu=FormatHistorique.texte(f.get("F"+r),"Oui"),inconnu=FormatHistorique.texte(f.get("F"+r),"Non");
            BigDecimal taux=n(f,(connu?"G":"I")+r);
            BigDecimal theorique=n(f,"I"+r);
            // Ligne rejetée par l'import (« Oui » sans taux réel) : elle ne figure pas dans le recalcul.
            if(connu&&f.get("G"+r)==null&&positif(theorique)&&proche(j,q.multiply(theorique))&&k!=null&&k.signum()>0){
                String msg="EMISSIONS FUGITIVES!G"+r+" : taux de fuite réel absent alors que « Oui » est indiqué ; le classeur applique le taux théorique ("
                    +fmt(k)+" tCO₂e), la ligne n'est pas reprise par l'import.";
                anomalies.add(msg);out.add(new Contribution(secteur,"EMISSIONS FUGITIVES!B"+r,msg,k.negate()));
                continue;
            }
            if(!connu&&!inconnu||!positif(taux)||taux.compareTo(BigDecimal.ONE)>0)continue;
            // Ne pas inférer un taux réel à partir d'un nombre sans format pourcentage.
            String adr="G"+r;
            if(connu&&b.postes().stream().filter(p->p.nom().equals("EMISSIONS FUGITIVES")).flatMap(p->p.cellules().stream()).noneMatch(c->c.adresse().equals(adr)&&c.format()!=null&&c.format().matches("0+(\\.0+)?%")))continue;
            BigDecimal attendu=q.multiply(taux);
            String source="EMISSIONS FUGITIVES!J"+r;
            BigDecimal tauxTheo=n(f,"I"+r);
            boolean cumul=connu&&positif(tauxTheo)&&tauxTheo.compareTo(BigDecimal.ONE)<=0&&proche(j,q.multiply(taux.add(tauxTheo)))&&!proche(j,attendu);
            boolean factorAbsent=fe==null||fe.signum()==0;
            if(connu&&!proche(j,attendu)){
                String message=source+" : fuite enregistrée "+fmt(j)+" kg, attendue "+fmt(attendu)+" kg selon le taux réel"+(cumul?" ; cumul avec le taux théorique confirmé numériquement.":".");
                anomalies.add(message);
                if(!factorAbsent&&positif(fe)&&proche(k,j.multiply(fe).movePointLeft(3)))
                    out.add(new Contribution(secteur,source,message,attendu.subtract(j).multiply(fe).movePointLeft(3)));
            }
            if(factorAbsent&&(f.get("D"+r)==null||f.get("D"+r) instanceof String x&&x.isBlank()||fe!=null&&fe.signum()==0)&&k!=null&&k.signum()==0){
                Facteur candidat=facteurFluide(ref,f.get("C"+r));
                if(candidat!=null&&!proche(attendu,BigDecimal.ZERO)){
                    String msg="EMISSIONS FUGITIVES!D"+r+" : facteur non exploité dans le résultat Excel ; "+candidat.adresse()+" = "+fmt(candidat.valeur())+" kgCO₂e/kg de fuite.";
                    anomalies.add(msg);
                    // Calcul à partir de la fuite corrigée ; ne jamais compter deux fois un cumul.
                    if(proche(j,attendu)||cumul)
                        out.add(new Contribution(secteur,"EMISSIONS FUGITIVES!D"+r,msg,attendu.multiply(candidat.valeur()).movePointLeft(3)));
                }
            }
        }
    }
    private static void achats(LecteurBilan.Bilan b,List<String> anomalies,List<Contribution> out){
        var a=cellules(b,"ACHATS");
        var d=FormatHistorique.decalage(a,Map.of("F4","Emissions GES (TCO2e/an)","G4","Incertitude","H4","Incertitude","A20","TOTAL - POSTE ACHATS"));
        if(d.isEmpty())return;
        int s=d.getAsInt();BigDecimal total=n(a,"D"+(20+s)),detail=BigDecimal.ZERO,incert=BigDecimal.ZERO;
        if(total==null)return;
        boolean incertLisible=true;
        for(int r=5+s;r<=19+s;r++){
            var f=n(a,"F"+r);
            if(f!=null)detail=detail.add(f);
            else if(a.containsKey("F"+r)&&!Objects.equals(a.get("F"+r),""))return;
            for(String c:List.of("G","H")){
                var x=n(a,c+r);
                if(x!=null)incert=incert.add(x);
                else if(a.containsKey(c+r)&&!Objects.equals(a.get(c+r),""))incertLisible=false;
            }
        }
        if(total.subtract(detail).abs().compareTo(new BigDecimal("0.01"))<=0)return;
        String source="ACHATS!D"+(20+s);
        String msg=source+" : total "+fmt(total)+" différent de la somme des seules émissions ("+fmt(detail)+"). Les colonnes d’incertitude ne sont pas des émissions.";
        anomalies.add(msg);
        if(incertLisible&&proche(total.subtract(detail),incert))
            out.add(new Contribution("Achats",source,msg+" L'écart correspond exactement aux colonnes d'incertitude.",detail.subtract(total)));
    }
    /**
     * Le total bâtiments du classeur vaut (somme des émissions réelles)/50 + somme des émissions par surface,
     * ligne par ligne et quelle que soit la réponse « ACV réalisée ? ». La plateforme compte l'un ou l'autre :
     * les émissions réelles si une ACV est déclarée, sinon le calcul par surface. Seuls les bâtiments repris
     * par l'import sont expliqués ici.
     */
    private static void batiments(LecteurBilan.Bilan b,List<String> anomalies,List<Contribution> out){
        var v=cellules(b,"BATIMENTS");
        if(!FormatHistorique.texte(v.get("F7"),"Emissions de GES réelles (TCO2e)")||!FormatHistorique.texte(v.get("M7"),"Emissions GES (TCO2e/an)")
            ||!FormatHistorique.texte(v.get("L7"),"Facteur d'émissions (kgCO2e/m²)")||!FormatHistorique.texte(v.get("A19"),"Total - poste bâtiment"))return;
        var poste=b.postes().stream().filter(p->p.nom().equals("BATIMENTS")).findFirst();
        if(poste.isEmpty())return;
        // Copie : la lecture du patrimoine ajoute ses propres avertissements, déjà présents dans le bilan.
        var copie=new LecteurBilan.Bilan(b.annee(),b.salaries(),b.etudiants(),b.nomSource(),b.secteurs(),b.total(),b.postes(),
            b.facteurs(),new ArrayList<>(),new ArrayList<>(),b.details());
        var retenus=new HashSet<String>();
        ImportPatrimoine.lire(poste.get(),v,copie).stream().filter(x->x.poste().equals("BATIMENTS")).forEach(x->retenus.add(x.source()));
        String secteur="Bâtiments, mobilier et parkings";
        BigDecimal cinquante=BigDecimal.valueOf(50);
        for(int r=8;r<=17;r++){
            if(!retenus.contains("BATIMENTS!A"+r))continue;
            BigDecimal f=n(v,"F"+r),m=n(v,"M"+r),l=n(v,"L"+r),h=n(v,"H"+r);
            boolean acv=FormatHistorique.texte(v.get("E"+r),"Oui");
            if(!acv&&f!=null&&f.signum()>0){
                BigDecimal part=f.divide(cinquante,10,java.math.RoundingMode.HALF_UP);
                String msg="BATIMENTS!F"+r+" : émissions réelles "+fmt(f)+" tCO₂e comptées par le classeur ("+fmt(part)+" tCO₂e/an) sans ACV déclarée, en plus du calcul par surface ; la plateforme ne les ajoute pas.";
                anomalies.add(msg);out.add(new Contribution(secteur,"BATIMENTS!F"+r,msg,part.negate()));
            }
            if(acv&&f!=null&&f.signum()>0&&AncienModeleV12.converti(b)){
                BigDecimal variation=f.divide(cinquante,10,java.math.RoundingMode.HALF_UP).subtract(f);
                String msg=AncienModeleV12.MARQUEUR+" — BATIMENTS!F"+r+" : ACV comptée en entier par l'ancien classeur ("+fmt(f)
                    +" tCO₂e) ; la plateforme l'amortit sur 50 ans ("+fmt(f.divide(cinquante,10,java.math.RoundingMode.HALF_UP))+" tCO₂e/an), comme le modèle actuel.";
                anomalies.add(msg);out.add(new Contribution(secteur,"BATIMENTS!F"+r,msg,variation));
            }
            if(acv&&m!=null&&m.signum()>0){
                String msg="BATIMENTS!M"+r+" : calcul par surface ("+fmt(m)+" tCO₂e/an) ajouté par le classeur à l'ACV déclarée ; la plateforme retient l'ACV seule.";
                anomalies.add(msg);out.add(new Contribution(secteur,"BATIMENTS!M"+r,msg,m.negate()));
            }
            if(!acv&&!v.containsKey("M"+r)&&l!=null&&l.signum()>0&&h!=null&&h.signum()>0){
                int seuil=b.annee()-50;
                final int ligne=r;
                boolean amorti=List.of("B","C").stream().anyMatch(c->anneeDe(v.get(c+ligne))>seuil);
                if(!amorti)continue;
                BigDecimal attendu=l.multiply(h).divide(BigDecimal.valueOf(50_000),10,java.math.RoundingMode.HALF_UP);
                String msg="BATIMENTS!M"+r+" : formule absente, le classeur ne compte pas ce bâtiment ; calcul par surface "+fmt(attendu)+" tCO₂e/an dans la plateforme.";
                anomalies.add(msg);out.add(new Contribution(secteur,"BATIMENTS!M"+r,msg,attendu));
            }
        }
    }
    /** Voyages vers une destination absente de la liste de la plateforme (ex. Kosovo) : non repris. */
    private static void destinationsInconnues(LecteurBilan.Bilan b,List<String> anomalies,List<Contribution> out){
        var v=cellules(b,"MOB INTERNATIO");
        var d=FormatHistorique.decalage(v,FormatHistorique.MOBILITE);
        if(d.isEmpty())return;
        int s=d.getAsInt();
        String total=null,distance=null;
        for(char c='I';c<='U';c++){
            Object t=v.get(""+c+(6+s));
            if(FormatHistorique.texte(t,"EGES total avec trainées de condensation"))total=""+c;
            if(t instanceof String x&&LecteurBilan.cle(x).startsWith("DISTANCE MOYENNE")&&distance==null)distance=""+c;
        }
        if(total==null)return;
        boolean formation=FormatHistorique.texte(v.get("I"+(6+s)),"Formation continue / exec");
        for(int r=9+s;r<=124+s;r++){
            if(!(v.get("B"+r) instanceof String pays)||pays.isBlank())continue;
            if(FormatHistorique.pays(pays,distance==null?null:v.get(distance+r))!=null)continue;
            BigDecimal t=n(v,total+r);
            if(t==null||t.signum()<=0)continue;
            boolean trajets=false;
            for(int j=0;j<(formation?8:6);j++){BigDecimal x=n(v,""+(char)('C'+j)+r);if(x!=null&&x.signum()>0)trajets=true;}
            if(!trajets)continue;
            String msg="MOB INTERNATIO!B"+r+" : destination « "+pays.strip()+" » absente de la liste des pays de la plateforme ; "+fmt(t)+" tCO₂e non reprises.";
            anomalies.add(msg);out.add(new Contribution("Déplacements internationaux","MOB INTERNATIO!B"+r,msg,t.negate()));
        }
    }
    /** Total déchets du classeur qui n'additionne pas toutes les lignes (ex. {@code SUM(F5:F8)} sans le textile). */
    private static void dechets(LecteurBilan.Bilan b,List<String> anomalies,List<Contribution> out){
        var v=cellules(b,"DECHETS");
        if(!FormatHistorique.texte(v.get("F4"),"Emissions GES (TCO2e/an)")||!FormatHistorique.texte(v.get("A5"),"Ordures ménagères"))return;
        BigDecimal total=n(v,"B11");
        if(total==null||!(v.get("A11") instanceof String t)||!LecteurBilan.cle(t).startsWith("TOTAL"))return;
        BigDecimal somme=BigDecimal.ZERO;
        for(int r=5;r<=9;r++){BigDecimal x=n(v,"F"+r);if(x!=null)somme=somme.add(x);else if(v.get("F"+r)!=null)return;}
        if(somme.subtract(total).abs().compareTo(new BigDecimal("0.01"))<=0)return;
        String msg="DECHETS!B11 : total du classeur "+fmt(total)+" tCO₂e alors que les lignes F5:F9 totalisent "+fmt(somme)+" tCO₂e ; la plateforme additionne toutes les lignes.";
        out.add(new Contribution("Déchets","DECHETS!B11",msg,somme.subtract(total)));
    }
    private static BigDecimal facteurClasseur(LecteurBilan.Bilan b,String type,String unite){
        var l=b.facteurs().stream().filter(f->LecteurBilan.cle(f.categorie()).equals("ENERGIE")&&f.type()!=null&&f.unite()!=null
            &&LecteurBilan.cle(f.type()).equals(LecteurBilan.cle(type))&&LecteurBilan.cle(f.unite()).equals(LecteurBilan.cle(unite))).map(LecteurBilan.LigneFacteur::valeur).distinct().toList();
        return l.size()==1?l.get(0):null;
    }
    /** Différences de méthode entre l'ancien modèle (version 1.2) et le modèle actuel, chiffrées à partir du classeur. */
    private static void ancienModele(LecteurBilan.Bilan b,List<String> anomalies,List<Contribution> out){
        if(!AncienModeleV12.converti(b))return;
        String ancien=AncienModeleV12.MARQUEUR+" — ";
        // Facteurs saisis dans l'onglet ENERGIE alors que la plateforme reprend ceux de l'onglet FACTEURS EMISSION.
        var e=cellules(b,"ENERGIE");
        if(FormatHistorique.texte(e.get("C6"),"En Tonnes")&&FormatHistorique.texte(e.get("D6"),"En MWh PCS")&&FormatHistorique.texte(e.get("E6"),"En m3")){
            Object[][] lignes={{7,"Gaz"},{8,"Fioul"},{9,"Bois granulé français"},{11,"Electricité usage chauffage"},{12,"Electricité tous usage"},{13,"Eau"}};
            String[][] unites={{"C","kgCO2e/tonnes"},{"D","kgCO2e/MWh PCS"},{"E","kgCO2e/m3"}};
            for(Object[] l:lignes){
                int r=(Integer)l[0];BigDecimal saisi=n(e,"G"+r);
                if(saisi==null)continue;
                for(String[] u:unites){
                    BigDecimal q=n(e,u[0]+r),ref=facteurClasseur(b,(String)l[1],u[1]);
                    if(q==null||q.signum()<=0||ref==null||proche(ref,saisi))continue;
                    String msg=ancien+"ENERGIE!G"+r+" : facteur saisi "+fmt(saisi)+" au lieu de "+fmt(ref)+" ("+l[1]+", "+u[1]+", onglet FACTEURS EMISSION) repris par la plateforme.";
                    anomalies.add(msg);out.add(new Contribution("Energie","ENERGIE!G"+r,msg,q.multiply(ref.subtract(saisi)).movePointLeft(3)));
                }
            }
        }
        // Parc automobile : hors secteurs dans l'ancien accueil, compté dans « Autres déplacements France » aujourd'hui.
        var auto=cellules(b,"AUTO");BigDecimal parc=n(auto,"C23");
        if(parc!=null&&parc.signum()>0&&FormatHistorique.texte(auto.get("A23"),"Total - poste bâtiment")){
            String msg=ancien+"AUTO!C23 : parc automobile ("+fmt(parc)+" tCO₂e selon l'ancien classeur) absent des secteurs de l'ancien accueil ; la plateforme le compte dans « Autres déplacements France » avec ses propres facteurs.";
            anomalies.add(msg);out.add(new Contribution("Autres déplacements France","AUTO!C23",msg,parc));
        }
        // Numérique : le modèle actuel ajoute un forfait réseaux et data centers (19 % du total).
        var num=cellules(b,"NUMERIQUE");BigDecimal equipements=n(num,"C47");
        if(equipements!=null&&equipements.signum()>0){
            BigDecimal forfait=equipements.multiply(new BigDecimal("0.19")).divide(new BigDecimal("0.81"),10,java.math.RoundingMode.HALF_UP);
            String msg=ancien+"NUMERIQUE : réseaux et data centers absents du total de l'ancien classeur ; la plateforme ajoute le forfait du modèle actuel ("+fmt(forfait)+" tCO₂e, 19 % du total).";
            anomalies.add(msg);out.add(new Contribution("Numérique","NUMERIQUE!C47",msg,forfait));
        }
        // Trains vers l'étranger saisis en km, sans nombre de trajets : non convertibles en voyages.
        var ad=cellules(b,"AUTRES DEPLACEMENTS");
        if(FormatHistorique.texte(ad.get("A8"),"Train")&&FormatHistorique.texte(ad.get("G4"),"Emissions GES (TCO2e)"))
            for(int r:AncienModeleV12.TRAINS_ETRANGER){
                BigDecimal g=n(ad,"G"+r);
                if(g==null||g.signum()<=0)continue;
                String msg=ancien+"AUTRES DEPLACEMENTS!B"+r+" : trains vers « "+Objects.toString(ad.get("B"+r),"?").strip()+" » saisis en km ("+fmt(g)+" tCO₂e), sans nombre de trajets ; non convertis en voyages.";
                anomalies.add(msg);out.add(new Contribution("Déplacements internationaux","AUTRES DEPLACEMENTS!G"+r,msg,g.negate()));
            }
        // Traînées de condensation : 1,7 partout dans l'ancien modèle, 1 pour les destinations courtes aujourd'hui.
        var mi=cellules(b,"MOB INTERNATIO");
        BigDecimal ecart=AncienModeleV12.TRAINEES_ANCIEN.subtract(BigDecimal.ONE);
        for(int r=9;r<=124;r++){
            BigDecimal brut=n(mi,"N"+r);
            if(!AncienModeleV12.sansTrainees(mi.get("B"+r))||brut==null||brut.signum()<=0)continue;
            String msg=ancien+"MOB INTERNATIO!B"+r+" : avion vers « "+mi.get("B"+r)+" » compté avec traînées ×1,7 par l'ancien classeur, ×1 dans le modèle actuel.";
            anomalies.add(msg);out.add(new Contribution("Déplacements internationaux","MOB INTERNATIO!O"+r,msg,brut.multiply(ecart).negate()));
        }
        // « Autres immobilisations » saisi à la main dans l'accueil, différent du total de l'onglet.
        var ai=cellules(b,"AUTRES IMMOB");BigDecimal historique=b.secteurs().get("Autres immobilisations");
        if(historique!=null&&FormatHistorique.texte(ai.get("A11"),"Total - poste photovoltaïque")&&FormatHistorique.texte(ai.get("A25"),"Total - poste bâtiment")){
            BigDecimal pv=n(ai,"F11"),autres=n(ai,"C25");
            if(pv!=null&&autres!=null&&pv.add(autres).subtract(historique).abs().compareTo(new BigDecimal("0.01"))>0){
                String msg=ancien+"ACCUEIL : « Autres immobilisations » saisi "+fmt(historique)+" tCO₂e alors que l'onglet AUTRES IMMOB totalise "+fmt(pv.add(autres))+" tCO₂e (F11 + C25).";
                anomalies.add(msg);out.add(new Contribution("Autres immobilisations","AUTRES IMMOB!F11",msg,pv.add(autres).subtract(historique)));
            }
        }
    }
    static List<BilanEcart> bilan(List<Contribution> contributions,List<ControleRecalculHistorique.Ecart> secteurs){
        var sommes=new LinkedHashMap<String,BigDecimal>();
        contributions.forEach(c->sommes.merge(c.secteur(),c.variation(),BigDecimal::add));
        return secteurs.stream().filter(e->sommes.containsKey(e.secteur())&&e.ecart()!=null)
            .map(e->{BigDecimal variation=sommes.get(e.secteur()),reste=BigDecimal.valueOf(e.ecart()).subtract(variation);
                return new BilanEcart(e.secteur(),variation,reste,reste.abs().compareTo(new BigDecimal("0.01"))<=0);}).toList();
    }
}

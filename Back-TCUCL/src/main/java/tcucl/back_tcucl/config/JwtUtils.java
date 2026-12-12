package tcucl.back_tcucl.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.SecureRandom;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

@Component
public class JwtUtils {

    private static final Logger log = LoggerFactory.getLogger(JwtUtils.class);
    /** Taille minimale d'une clé HS256 (RFC 7518, §3.2). */
    static final int TAILLE_MINIMALE_CLE = 32;
    /** Ancienne valeur par défaut publiée dans le dépôt : elle ne doit plus jamais signer de jeton. */
    static final String CLE_PUBLIEE = "4b62d85f81a74e50882fa4e87d1efd1234567890abcdef1234567890abcdef";

    @Value("${app.JWT_KEY:}")
    private String jwtSecret;

    @Autowired
    private Environment environnement;

    private byte[] cle;

    @Value("${app.JWT_EXPIRATION_MS}")
    private long jwtExpirationMs;

    public String generateToken(String username){
        Map<String, Object> claims = new HashMap<>();
        return createToken(claims, username);
    }

    private String createToken(Map<String, Object> claims, String username){
        return Jwts.builder()
                .setClaims(claims)
                .setSubject(username)
                .setIssuedAt(new Date(System.currentTimeMillis()))
                .setExpiration(new Date(System.currentTimeMillis() + jwtExpirationMs))
                .signWith(getSignKey(), SignatureAlgorithm.HS256)
                .compact();
    }

    @PostConstruct
    void initialiserCle() {
        cle = cleDeSignature(jwtSecret, environnement.acceptsProfiles(Profiles.of("dev & !prod & !production")));
    }

    /**
     * Le profil local dev autorise une clé aléatoire. Les autres profils exigent une clé configurée.
     * Une clé trop courte ou déjà publiée empêche le démarrage.
     */
    static byte[] cleDeSignature(String configuree, boolean environnementLocal) {
        if (configuree == null || configuree.isBlank()) {
            if (!environnementLocal) {
                throw new IllegalStateException("APP_JWT_KEY obligatoire hors profil local dev.");
            }
            log.warn("APP_JWT_KEY absente : clé JWT aléatoire générée. Les sessions seront perdues à chaque redémarrage. "
                    + "Définissez APP_JWT_KEY (au moins {} caractères aléatoires) en production.", TAILLE_MINIMALE_CLE);
            byte[] aleatoire = new byte[TAILLE_MINIMALE_CLE * 2];
            new SecureRandom().nextBytes(aleatoire);
            return aleatoire;
        }
        String valeur = configuree.strip();
        if (CLE_PUBLIEE.equals(valeur))
            throw new IllegalStateException("APP_JWT_KEY reprend la clé d'exemple publiée dans le dépôt : générez une clé propre à l'environnement.");
        byte[] octets = valeur.getBytes(StandardCharsets.UTF_8);
        if (octets.length < TAILLE_MINIMALE_CLE)
            throw new IllegalStateException("APP_JWT_KEY trop courte : au moins " + TAILLE_MINIMALE_CLE + " octets attendus.");
        return octets;
    }

    private Key getSignKey() {
        return new SecretKeySpec(cle, SignatureAlgorithm.HS256.getJcaName());
    }

    public Boolean validateToken(String token, UserDetails userDetails){
        String username = extractUsername(token);
        return (username.equals(userDetails.getUsername()) && !isTokenExpired(token));
    }

    private boolean isTokenExpired(String token) {
        return extractExpirationDate(token).before(new Date());
    }


    public String extractUsername(String token) {
        return extractClaims(token, Claims::getSubject);
    }

    private Date extractExpirationDate(String token) {
        return extractClaims(token, Claims::getExpiration);
    }

    public Date extractIssuedAt(String token) {
        return extractClaims(token, Claims::getIssuedAt);
    }

    private <T> T extractClaims(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    private Claims extractAllClaims(String token) {
        return Jwts.parser()
                .setSigningKey(getSignKey())
                .parseClaimsJws(token)
                .getBody();
    }

}


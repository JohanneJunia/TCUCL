package tcucl.back_tcucl.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import tcucl.back_tcucl.service.impl.FacteursManquantsRequete;

/**
 * Ouvre un relevé des facteurs manquants pour chaque requête et l'expose dans les en-têtes
 * {@value FacteursManquantsRequete#ENTETE} et {@value FacteursManquantsRequete#ENTETE_DETAIL}.
 */
@Configuration
public class FacteursManquantsWeb implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                FacteursManquantsRequete.ouvrir();
                return true;
            }

            @Override
            public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
                FacteursManquantsRequete.fermer();
            }
        });
    }

    @ControllerAdvice
    public static class EnTete implements ResponseBodyAdvice<Object> {
        @Override
        public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
            return true;
        }

        @Override
        public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType contentType,
                                      Class<? extends HttpMessageConverter<?>> converterType,
                                      ServerHttpRequest request, ServerHttpResponse response) {
            var manquants = FacteursManquantsRequete.lire();
            if (!manquants.isEmpty()) {
                response.getHeaders().set(FacteursManquantsRequete.ENTETE, String.valueOf(manquants.size()));
                response.getHeaders().set(FacteursManquantsRequete.ENTETE_DETAIL, FacteursManquantsRequete.detailEncode(manquants));
            }
            return body;
        }
    }
}

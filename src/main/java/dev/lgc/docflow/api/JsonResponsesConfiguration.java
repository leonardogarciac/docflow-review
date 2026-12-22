package dev.lgc.docflow.api;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.config.annotation.ContentNegotiationConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Se responde en JSON pida lo que pida {@code Accept} (DD-17). Si se negociara, un tipo incompatible
 * daría un 406 sin código ni mensaje, con el documento ya creado (RF-68). No alcanza a Actuator, cuyo
 * mapeo sigue negociando.
 */
@Configuration(proxyBeanMethods = false)
class JsonResponsesConfiguration implements WebMvcConfigurer {

	@Override
	public void configureContentNegotiation(ContentNegotiationConfigurer configurer) {
		configurer.ignoreAcceptHeader(true).defaultContentType(MediaType.APPLICATION_JSON);
	}

}

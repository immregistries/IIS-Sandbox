package org.immregistries.iis.kernal.service;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Issuer ("iss") written into the verifiable credentials built by the VCI demo pages.
 * <p>
 * The issuer comes from the {@code iis.vci.issuer-url} property (environment variable IIS_VCI_ISSUER_URL). When that
 * property is blank, the issuer is derived from the incoming request: its scheme and host, plus the servlet context
 * path, plus /issuer. No host name is hard-coded.
 */
@Service
public class VciIssuerUrlService {

	static final String ISSUER_PATH = "/issuer";

	private final String configuredIssuerUrl;

	public VciIssuerUrlService(@Value("${iis.vci.issuer-url:}") String configuredIssuerUrl) {
		this.configuredIssuerUrl = configuredIssuerUrl;
	}

	public String getIssuerUrl(HttpServletRequest request) {
		if (configuredIssuerUrl != null && !configuredIssuerUrl.isBlank()) {
			return configuredIssuerUrl.trim();
		}
		return ServletUriComponentsBuilder.fromRequest(request)
			.replacePath(request.getContextPath())
			.replaceQuery(null)
			.fragment(null)
			.path(ISSUER_PATH)
			.build()
			.toUriString();
	}
}

package org.immregistries.iis.kernal.controllers.rest;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.immregistries.iis.kernal.IisRequestAttribute;
import org.immregistries.iis.kernal.controllers.IisRestPath;
import org.immregistries.iis.kernal.logic.hl7v2.BaseIISSOAPServer;
import org.immregistries.iis.kernal.logic.hl7v2.handling.V2IncomingMessageHandler;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.iis.kernal.security.RequestTenantUtil;
import org.immregistries.iis.kernal.security.TenantAuthService;
import org.immregistries.smm.cdc.CDCWSDLServer;
import org.immregistries.smm.cdc.Fault;
import org.immregistries.smm.cdc.SubmitSingleMessage;
import org.immregistries.smm.cdc.UnknownFault;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.PrintWriter;

import static org.immregistries.iis.kernal.controllers.servlet.TenantController.TENANT_NAME;

@RestController
@RequestMapping({ IisRestPath.BasePath.REST_PATH + "/soap", IisRestPath.REST_TENANT_PATH + "/soap",
		"/tenant/{tenantName}/soap" })
public class SoapRestController {

	@Autowired
	private TenantAuthService tenantAuthService;
	@Autowired
	private RequestTenantUtil requestTenantUtil;
	@Autowired
	private V2IncomingMessageHandler handler;

	@PostMapping
	protected void doPost(HttpServletRequest req, HttpServletResponse resp,
								 @RequestAttribute(value = IisRequestAttribute.TENANT_REQUEST_ATTRIBUTE, required = false) Tenant tenant,
								 @PathVariable(name = TENANT_NAME, required = false) String tenantNameFromPath)
			throws ServletException, IOException {

		String tenantName;
		if (tenant != null) {
			tenantName = tenant.getOrganizationName();
		} else {
			/*
			 * No resolved tenant (for example the caller is not logged in with a session). Keep the
			 * tenant named in the URL so that authorize() checks the SOAP credentials against it,
			 * instead of falling back to the facility id in the SOAP body.
			 */
			tenantName = tenantNameFromPath;
		}
		String path = req.getPathInfo();
		final String processorName = path == null ? "" : (path.startsWith("/") ? path.substring(1) : path);
		CDCWSDLServer server = new BaseIISSOAPServer(tenantName, tenantAuthService, requestTenantUtil) {
			@Override
			public void process(SubmitSingleMessage ssm, PrintWriter out) throws Fault {
				String message = ssm.getHl7Message();

				String ack;
				try {
					/*
					 * Tenant is accessed through RequestContext, and was previously set through the
					 * authorize method of WSDL server
					 */
					Tenant tenant = requestTenantUtil.extractTenantFromRequestContext();
					if (tenant == null) {
						throw new SecurityException("Username/password combination is unrecognized");
					} else {
						ack = handler.process(message, tenant, null);
					}
				} catch (Exception e) {
					throw new UnknownFault("Unable to process request: " + e.getMessage(), e);
				}
				out.print(ack);
			}
		};
		server.setProcessorName(processorName);
		server.process(req, resp);
	}
}

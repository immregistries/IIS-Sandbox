package org.immregistries.iis.kernal.logic.recommendations;

import org.hl7.fhir.instance.model.api.IAnyResource;
import org.hl7.fhir.instance.model.api.IBaseParameters;
import org.immregistries.codebase.client.CodeMap;
import org.immregistries.codebase.client.generated.Code;
import org.immregistries.codebase.client.reference.CodesetType;
import org.immregistries.iis.kernal.enums.ProcessingFlavor;
import org.immregistries.iis.kernal.logic.recommendations.step.StepForecastConnector;
import org.immregistries.iis.kernal.model.BusinessIdentifier;
import org.immregistries.iis.kernal.model.IisPatient;
import org.immregistries.iis.kernal.model.IisRecommendation;
import org.immregistries.iis.kernal.model.IisVaccination;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.iis.kernal.services.CodeMapManagerService;
import org.immregistries.vfa.connect.ConnectFactory;
import org.immregistries.vfa.connect.ConnectorInterface;
import org.immregistries.vfa.connect.model.*;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.util.*;


public abstract class CdsQueryService<ImmunizationRecommendation extends IAnyResource, Parameters extends IBaseParameters> {
	protected final Logger logger = LoggerFactory.getLogger(this.getClass());
	@Autowired
	private CodeMapManagerService codeMapManagerService;
	@Autowired
	private CdsConnectionPropertiesService cdsConnectionPropertiesService;

	public abstract ImmunizationRecommendation queryCds(Tenant tenant, Date date, IisPatient iisPatient);

	/**
	 * Queries CDS and returns Parameters with ImmunizationEvaluations and ImmunizationRecommendations
	 * @param tenant Tenant
	 * @param date Date
	 * @param iisPatient Patient
	 * @param iisVaccinationList
	 * @return Fhir Parameters with evaluation and recommendation filled
	 */
	public abstract Parameters queryCds(Tenant tenant, Date date, IisPatient iisPatient, List<? extends IisVaccination> iisVaccinationList);

	public @NotNull IisRecommendation lonestarIisRecommendation(Tenant tenant, Date date, IisPatient iisPatient, List<ForecastActual> forecastActualList) {
		IisRecommendation iisRecommendation = new IisRecommendation(iisPatient, forecastActualList, date);
		iisRecommendation.getBusinessIdentifierList().add(new BusinessIdentifier(UUID.randomUUID().toString().split("-")[0]));
		iisRecommendation.setAuthority(new BusinessIdentifier("IIS-Sandbox/tenantAndLonestar", tenant.getOrganizationName()));
		return iisRecommendation;
	}

	public List<ForecastActual> doForecast(IisPatient patient, List<? extends IisVaccination> iisVaccinations, Tenant tenant, Date date) {
		return forecast(patient, iisVaccinations, tenant, date).getForecastActualList();
	}

	/**
	 * Calls the configured CDS engine and reports whether the engine answered. Unlike a bare null list, the result
	 * distinguishes "the engine failed" from "the engine returned no forecast", so a query response can say that the
	 * evaluation and forecast are missing because the engine is down.
	 */
	public CdsForecastResult forecast(IisPatient patient, List<? extends IisVaccination> iisVaccinations, Tenant tenant, Date date) {
		CodeMap codeMap = codeMapManagerService.getCodeMap();
		List<ForecastActual> forecastActualList = null;
		Set<ProcessingFlavor> processingFlavorSet = tenant.getProcessingFlavorSet();
		String engineUrl = null;
		try {
			TestCase testCase = new TestCase();
			testCase.setEvalDate(date);
			CdsConnectionProperties.CdsConnection cdsConnection = selectConnection(processingFlavorSet);
			boolean stepAdapter = StepForecastConnector.ADAPTER.equalsIgnoreCase(cdsConnection.getAdapter());
			if (patient != null) {
				testCase.setPatientSex(patient.getSex());
				testCase.setPatientDob(patient.getBirthDate());
			} else {
				testCase.setPatientSex("F");
			}
			List<TestEvent> testEventList = new ArrayList<>();
			for (IisVaccination vaccination : iisVaccinations) {
				Code cvxCode = codeMap.getCodeForCodeset(CodesetType.VACCINATION_CVX_CODE, vaccination.getVaccineCvxCode());
				if (cvxCode == null) {
					continue;
				}
				if ("D".equals(vaccination.getActionCode())) {
					continue;
				}
				int cvx;
				try {
					cvx = Integer.parseInt(vaccination.getVaccineCvxCode());
					TestEvent testEvent = new TestEvent(cvx, vaccination.getAdministeredDate());
					if (testEvent.getEvent() == null) {
						// The connector library only knows the CVX codes in its own list (nothing newer than 213, so
						// not PCV15/PCV20 215/216 or the COVID-19 and RSV codes in the 300s). Without an event LoneStar
						// never receives the dose and ICE cannot build its request, so build the event from the code
						// map entry. An engine that does not know the code reports an error, and the caller then says
						// the forecast is unavailable instead of returning one that ignores the dose.
						testEvent.setEvent(vaccinationEvent(vaccination.getVaccineCvxCode(), cvxCode.getLabel()));
					}
					testEventList.add(testEvent);
					vaccination.setTestEvent(testEvent);
				} catch (NumberFormatException ignored) {
				}
			}
			testCase.setTestEventList(testEventList);
			Software software = new Software();
			engineUrl = cdsConnection.getUrl();
			if (engineUrl == null || engineUrl.isBlank()) {
				logger.error("No CDS engine URL is configured for connection {}", cdsConnection.getName());
				return CdsForecastResult.engineUnavailable(engineUrl, "no CDS engine URL configured");
			}
			software.setServiceUrl(engineUrl);
			software.setService(cdsConnection.getService());

			ConnectorInterface connector;
			if (stepAdapter) {
				connector = new StepForecastConnector(engineUrl);
			} else {
				connector = ConnectFactory.createConnecter(software, VaccineGroup.getForecastItemList());
			}
			if (connector == null) {
				logger.error("No CDS connector for service {} at {}", cdsConnection.getService(), engineUrl);
				return CdsForecastResult.engineUnavailable(engineUrl, "unsupported CDS service " + cdsConnection.getService());
			}
			connector.setLogText(false);
			SoftwareResult softwareResult = new SoftwareResult();
			forecastActualList = connector.queryForForecast(testCase, softwareResult);
			if (forecastActualList == null || softwareResult.getSoftwareResultStatus() == SoftwareResultStatus.PROBLEM) {
				logger.error("CDS engine {} did not return a forecast (status {})", engineUrl, softwareResult.getSoftwareResultStatus());
				return CdsForecastResult.engineUnavailable(engineUrl, "engine reported a problem");
			}
		} catch (Exception e) {
			logger.error("Unable to query the CDS engine at {} for a forecast", engineUrl, e);
			return CdsForecastResult.engineUnavailable(engineUrl, rootCauseMessage(e));
		}
		return CdsForecastResult.success(forecastActualList, engineUrl);
	}

	/**
	 * The engine connection for a tenant. StepIntoCDSi is the default. LoneStar is used only when the tenant name
	 * carries the LoneStar flavor, and ICE only when it carries the Ice flavor. Ice wins when a tenant name carries
	 * both Ice and LoneStar. The Step flavor is not needed to reach Step; it is kept so existing Step tenant names
	 * keep working, and it does not override an explicit LoneStar flavor.
	 * <p>
	 * When Step cannot be reached or returns an error, the result is {@code engineUnavailable} with the reason. It is
	 * never replaced by a LoneStar answer or a sample forecast, so a caller can tell the forecast is missing.
	 */
	CdsConnectionProperties.CdsConnection selectConnection(Set<ProcessingFlavor> processingFlavorSet) {
		if (processingFlavorSet.contains(ProcessingFlavor.ICE)) {
			return cdsConnectionPropertiesService.getDefaultIceConnection();
		}
		if (processingFlavorSet.contains(ProcessingFlavor.LONESTAR)) {
			return cdsConnectionPropertiesService.getDefaultConnection();
		}
		return cdsConnectionPropertiesService.getDefaultStepConnection();
	}

	private static Event vaccinationEvent(String cvx, String label) {
		Event event = new Event();
		event.setEventType(EventType.VACCINATION);
		event.setVaccineCvx(cvx);
		event.setLabel(label == null || label.isBlank() ? "CVX " + cvx : label);
		return event;
	}

	private static String rootCauseMessage(Throwable t) {
		Throwable cause = t;
		while (cause.getCause() != null && cause.getCause() != cause) {
			cause = cause.getCause();
		}
		String message = cause.getMessage();
		return cause.getClass().getSimpleName() + (message == null || message.isBlank() ? "" : ": " + message);
	}

}

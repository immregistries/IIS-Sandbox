package org.immregistries.iis.kernal.logic.recommendations;

import ca.uhn.fhir.jpa.searchparam.SearchParameterMap;
import ca.uhn.fhir.jpa.starter.annotations.OnR5Condition;
import ca.uhn.fhir.rest.param.ReferenceParam;
import ca.uhn.fhir.rest.server.exceptions.BaseServerResponseException;
import ca.uhn.fhir.rest.server.exceptions.InternalErrorException;
import ca.uhn.fhir.rest.server.exceptions.UnclassifiedServerFailureException;
import org.hl7.fhir.r5.model.ImmunizationEvaluation;
import org.hl7.fhir.r5.model.ImmunizationRecommendation;
import org.hl7.fhir.r5.model.Parameters;
import org.immregistries.iis.kernal.mapping.mappers.resources.r5.ImmunizationEvaluationMapperR5;
import org.immregistries.iis.kernal.mapping.mappers.resources.r5.ImmunizationRecommendationMapperR5;
import org.immregistries.iis.kernal.mapping.requesters.FhirSearchRequester;
import org.immregistries.iis.kernal.model.*;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.hl7.fhir.r5.model.OperationOutcome;
import org.immregistries.vfa.connect.model.ForecastActual;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Conditional;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;

import static org.immregistries.iis.kernal.FhirConstants.EVALUATION;
import static org.immregistries.iis.kernal.FhirConstants.OUTCOME;
import static org.immregistries.iis.kernal.FhirConstants.RECOMMENDATION;

@Service
@Conditional(OnR5Condition.class)
public class CdsQueryServiceR5 extends CdsQueryService<ImmunizationRecommendation, Parameters> {

	@Autowired
	private ImmunizationRecommendationMapperR5 immunizationRecommendationMapperR5;
	@Autowired
	private ImmunizationEvaluationMapperR5 immunizationEvaluationMapperR5;

	@Autowired
	private FhirSearchRequester fhirSearchRequester;

	public ImmunizationRecommendation queryCds(Tenant tenant, Date date, IisPatient iisPatient) {
		List<VaccinationMaster> vaccinationMasterList = fhirSearchRequester.searchVaccinationMasterPreferGolden(
			new SearchParameterMap("patient",
				new ReferenceParam("Patient/" + iisPatient.getPatientId()).setMdmExpand(true)));
		Parameters parameters = queryCds(tenant, date, iisPatient, vaccinationMasterList);
		return (ImmunizationRecommendation) parameters
			.getParameter(RECOMMENDATION).getResource();
	}

	public Parameters queryCds(Tenant tenant, Date date, IisPatient iisPatient,
																	 List<? extends IisVaccination> iisVaccinationList) {
		return buildParameters(forecast(iisPatient, iisVaccinationList, tenant, date), tenant, date, iisPatient,
			iisVaccinationList);
	}

	/**
	 * Forecast for the $immds-forecast operation. Unlike {@link #queryCds}, it never answers with a recommendation when
	 * the CDS engine could not be reached or returned an error: it throws a server exception whose body is an
	 * OperationOutcome (HTTP 503 for an unavailable engine, 500 for any other failure).
	 */
	public Parameters queryCdsOrFail(Tenant tenant, Date date, IisPatient iisPatient,
																	 List<? extends IisVaccination> iisVaccinationList) {
		try {
			CdsForecastResult cdsForecastResult = forecast(iisPatient, iisVaccinationList, tenant, date);
			if (cdsForecastResult.isEngineUnavailable()) {
				String diagnostics = cdsForecastResult.unavailableNoticeText()
					+ ". No recommendation or evaluation was produced.";
				logger.error("$immds-forecast not answered: {}", diagnostics);
				throw new UnclassifiedServerFailureException(503, diagnostics,
					errorOutcome(OperationOutcome.IssueType.TRANSIENT, diagnostics));
			}
			return buildParameters(cdsForecastResult, tenant, date, iisPatient, iisVaccinationList);
		} catch (BaseServerResponseException e) {
			throw e;
		} catch (Exception e) {
			logger.error("$immds-forecast failed", e);
			String diagnostics = "The forecast could not be produced because of an unexpected error ("
				+ e.getClass().getSimpleName() + "). No recommendation or evaluation was produced.";
			throw new InternalErrorException(diagnostics, errorOutcome(OperationOutcome.IssueType.EXCEPTION, diagnostics));
		}
	}

	/**
	 * Error OperationOutcome used as the body of a failed $immds-forecast response.
	 */
	public static OperationOutcome errorOutcome(OperationOutcome.IssueType code, String diagnostics) {
		OperationOutcome outcome = new OperationOutcome();
		outcome.addIssue()
			.setSeverity(OperationOutcome.IssueSeverity.ERROR)
			.setCode(code)
			.setDiagnostics(diagnostics);
		return outcome;
	}

	private Parameters buildParameters(CdsForecastResult cdsForecastResult, Tenant tenant, Date date,
																		 IisPatient iisPatient, List<? extends IisVaccination> iisVaccinationList) {
		boolean engineUnavailable = cdsForecastResult.isEngineUnavailable();
		// An unavailable engine gives an empty recommendation (never a sample), plus an OperationOutcome saying why.
		List<ForecastActual> forecastActualList = engineUnavailable ? List.of() : cdsForecastResult.getForecastActualList();
		IisRecommendation iisRecommendation = lonestarIisRecommendation(tenant, date, iisPatient, forecastActualList);

		ImmunizationRecommendation immunizationRecommendation = immunizationRecommendationMapperR5.fhirObject(iisRecommendation);

		Parameters parameters = new Parameters();
		parameters.addParameter().setResource(immunizationRecommendation).setName(RECOMMENDATION);
		if (engineUnavailable) {
			parameters.addParameter().setName(OUTCOME).setResource(unavailableOutcome(cdsForecastResult));
			return parameters;
		}
		for (IisVaccination iisVaccination : iisVaccinationList) {
			IisEvaluation iisEvaluation = new IisEvaluation(iisVaccination, date);
			ImmunizationEvaluation immunizationEvaluation = immunizationEvaluationMapperR5.fhirObject(iisEvaluation);
			if (immunizationEvaluation != null) {
				parameters.addParameter().setResource(immunizationEvaluation).setName(EVALUATION);
			}
		}
		return parameters;
	}



	/**
	 * Informational OperationOutcome for a $immds-forecast response when the CDS engine could not be reached or
	 * returned an error. The response still carries an (empty) recommendation, so callers get a normal Parameters.
	 */
	public static OperationOutcome unavailableOutcome(CdsForecastResult cdsForecastResult) {
		OperationOutcome outcome = new OperationOutcome();
		outcome.addIssue()
			.setSeverity(OperationOutcome.IssueSeverity.INFORMATION)
			.setCode(OperationOutcome.IssueType.INFORMATIONAL)
			.setDiagnostics(cdsForecastResult.unavailableNoticeText());
		return outcome;
	}
}

package org.immregistries.iis.kernal.logic.hl7v2.handling;

import org.immregistries.iis.kernal.enums.ProcessingFlavor;
import org.immregistries.iis.kernal.logic.hl7v2.ack.IisAckBuilder;
import org.immregistries.iis.kernal.logic.hl7v2.ack.IisHL7UtilService;
import org.immregistries.iis.kernal.model.ack.IisReportable;
import org.immregistries.iis.kernal.model.ack.IisReportableSeverityLevel;
import org.immregistries.iis.kernal.persisted.entities.Tenant;
import org.immregistries.iis.kernal.security.RequestTenantUtil;
import org.immregistries.mqe.validator.MqeMessageServiceResponse;
import org.immregistries.mqe.vxu.MqeMessageHeader;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MedlarAckFlavorTest {

	static void set(Object target, String name, Object value) throws Exception {
		Class<?> c = target.getClass();
		while (c != null) {
			try {
				Field f = c.getDeclaredField(name);
				f.setAccessible(true);
				f.set(target, value);
				return;
			} catch (NoSuchFieldException e) {
				c = c.getSuperclass();
			}
		}
		throw new NoSuchFieldException(name);
	}

	private static IisReportable reportable(IisReportableSeverityLevel severity, String message) {
		IisReportable r = new IisReportable();
		r.setSeverity(severity);
		r.setReportedMessage(message);
		r.setDiagnosticMessage(message);
		return r;
	}

	private static final String VXU = "MSH|^~`&|TEST|TEST|IIS|IIS|20261221||VXU^V04^VXU_V04|MSG1|P|2.5.1||||||||Z22^CDCPHINVS`rPID|1||MRN1^^^AIRA-TEST^MR||Granta^Elizabeth||20200101|F`r".replace((char) 96, (char) 92);

	private String ack(Set<ProcessingFlavor> flavors) throws Exception {
		IisHL7UtilService util = new IisHL7UtilService();
		IisAckBuilder builder = new IisAckBuilder();
		set(builder, "iisHL7UtilService", util);
		Tenant tenant = new Tenant();
		tenant.setOrganizationName("TEST");
		RequestTenantUtil tenantUtil = new RequestTenantUtil() {
			@Override
			public Tenant extractTenantFromRequestContext() {
				return tenant;
			}
		};
		V2IncomingMessageHandler handler = new V2IncomingMessageHandler();
		set(handler, "ackBuilder", builder);
		set(handler, "requestTenantUtil", tenantUtil);

		MqeMessageHeader header = new MqeMessageHeader();
		header.setMessageProfile("Z22");
		header.setMessageControl("MSG1");
		MqeMessageServiceResponse response = new MqeMessageServiceResponse();
		response.setMessageObjects(new org.immregistries.mqe.vxu.MqeMessageReceived());
		response.getMessageObjects().setMessageHeader(header);

		List<IisReportable> reportables = new ArrayList<>();
		reportables.add(reportable(IisReportableSeverityLevel.ERROR, "ERRORTEXT"));
		reportables.add(reportable(IisReportableSeverityLevel.WARN, "WARNINGTEXT"));
		reportables.add(reportable(IisReportableSeverityLevel.INFO, "INFOTEXT"));
		return handler.buildResultWithValidation(new org.immregistries.smm.tester.manager.HL7Reader(VXU), response, reportables, flavors);
	}

	@Test
	void medlarKeepsErrorsAndDropsWarningsAndInfos() throws Exception {
		String ack = ack(EnumSet.of(ProcessingFlavor.MEDLAR));
		assertTrue(ack.contains("ERRORTEXT"), ack);
		assertFalse(ack.contains("WARNINGTEXT"), ack);
		assertFalse(ack.contains("INFOTEXT"), ack);
		assertTrue(ack.contains("MSA|AE|"), ack);
	}

	@Test
	void withoutMedlarAllSeveritiesAreReturned() throws Exception {
		String ack = ack(EnumSet.noneOf(ProcessingFlavor.class));
		assertTrue(ack.contains("ERRORTEXT"), ack);
		assertTrue(ack.contains("WARNINGTEXT"), ack);
		assertTrue(ack.contains("INFOTEXT"), ack);
	}
}

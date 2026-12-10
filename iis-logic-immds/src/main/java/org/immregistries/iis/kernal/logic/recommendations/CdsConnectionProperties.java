package org.immregistries.iis.kernal.logic.recommendations;

import org.immregistries.vfa.connect.model.Service;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "iis.cds")
@Configuration
@EnableConfigurationProperties
public class CdsConnectionProperties {

	private String default_connection = "";
	private String default_ice_connection = "";
	private String default_step_connection = "";
	private List<CdsConnection> connections = new ArrayList<>();

	public List<CdsConnection> getConnections() {
		return connections;
	}

	public void setConnections(List<CdsConnection> connections) {
		this.connections = connections;
	}

	public String getDefault_connection() {
		return default_connection;
	}

	public void setDefault_connection(String default_connection) {
		this.default_connection = default_connection;
	}

	public String getDefault_ice_connection() {
		return default_ice_connection;
	}

	public void setDefault_ice_connection(String default_ice_connection) {
		this.default_ice_connection = default_ice_connection;
	}

	public String getDefault_step_connection() {
		return default_step_connection;
	}

	public void setDefault_step_connection(String default_step_connection) {
		this.default_step_connection = default_step_connection;
	}

	public static class CdsConnection {
		private String url = "";
		private String name = "";
		private Service service = Service.LSVF;
		/**
		 * Name of a forecast adapter built into the IIS, used instead of a VaccineForecastConnector service. "step"
		 * reads StepIntoCDSi's plain-text forecast. Blank uses {@link #service}.
		 */
		private String adapter = "";

		public String getUrl() {
			return url;
		}

		public void setUrl(String url) {
			this.url = url;
		}

		public String getName() {
			return name;
		}

		public void setName(String name) {
			this.name = name;
		}

		public Service getService() {
			return service;
		}

		public void setService(Service service) {
			this.service = service;
		}

		public String getAdapter() {
			return adapter;
		}

		public void setAdapter(String adapter) {
			this.adapter = adapter;
		}

		@Override
		public String toString() {
			return "CdsConnection{" +
				"url='" + url + '\'' +
				", name='" + name + '\'' +
				", service=" + service +
				", adapter='" + adapter + '\'' +
				'}';
		}
	}


}

package org.immregistries.iis.kernal.service.mdm;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Date;
import java.util.List;

/** An MDM clear or submit batch job started or looked up by an admin. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AdminMdmJob {
	private String jobId;
	private String operation;
	private String tenantName;
	private List<String> resourceTypes;
	private String status;
	private Date startTime;
	private Date endTime;
	private String errorMessage;

	public String getJobId() { return jobId; }
	public void setJobId(String jobId) { this.jobId = jobId; }
	public String getOperation() { return operation; }
	public void setOperation(String operation) { this.operation = operation; }
	public String getTenantName() { return tenantName; }
	public void setTenantName(String tenantName) { this.tenantName = tenantName; }
	public List<String> getResourceTypes() { return resourceTypes; }
	public void setResourceTypes(List<String> resourceTypes) { this.resourceTypes = resourceTypes; }
	public String getStatus() { return status; }
	public void setStatus(String status) { this.status = status; }
	public Date getStartTime() { return startTime; }
	public void setStartTime(Date startTime) { this.startTime = startTime; }
	public Date getEndTime() { return endTime; }
	public void setEndTime(Date endTime) { this.endTime = endTime; }
	public String getErrorMessage() { return errorMessage; }
	public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
}

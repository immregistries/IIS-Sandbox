package org.immregistries.iis.kernal.service.mdm;

import org.springframework.http.HttpStatus;

/** A refused admin MDM request, with the HTTP status to answer it with. */
public class AdminMdmException extends RuntimeException {
	private final HttpStatus status;

	public AdminMdmException(HttpStatus status, String message) {
		super(message);
		this.status = status;
	}

	public HttpStatus getStatus() {
		return status;
	}
}

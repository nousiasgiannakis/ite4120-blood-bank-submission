package ee.taltech.ite4120.bloodbank.central;

import org.helex.commons.exception.ApiClientException;

public class CentralAuthorityUnavailableException extends ApiClientException {
	public CentralAuthorityUnavailableException(String message) {
		super(message);
	}
}

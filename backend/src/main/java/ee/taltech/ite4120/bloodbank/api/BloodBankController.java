package ee.taltech.ite4120.bloodbank.api;

import ee.taltech.ite4120.bloodbank.central.CentralConfirmation;
import ee.taltech.ite4120.bloodbank.model.BloodUnit;
import ee.taltech.ite4120.bloodbank.model.Donation;
import ee.taltech.ite4120.bloodbank.model.Donor;
import ee.taltech.ite4120.bloodbank.model.Operation;
import ee.taltech.ite4120.bloodbank.model.SurgeryRoom;
import ee.taltech.ite4120.bloodbank.model.UnitEvent;
import ee.taltech.ite4120.bloodbank.service.BloodBankService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bloodbank")
@Tag(name = "Blood bank", description = "Fictional local blood donations, inventory and allocation")
public class BloodBankController {
	private final BloodBankService service;

	public BloodBankController(BloodBankService service) {
		this.service = service;
	}

	@GetMapping("/donors")
	public BloodBankService.Page<Donor> donors(@RequestParam(required = false) String textContains,
			@RequestParam(defaultValue = "false") boolean includeRetired,
			@RequestParam(defaultValue = "50") int limit, @RequestParam(defaultValue = "0") int offset,
			@RequestParam(defaultValue = "donorCode") String sort) {
		return service.donorPage(textContains, includeRetired, limit, offset, sort);
	}

	@GetMapping("/donors/{id}")
	public Donor donor(@PathVariable Long id) {
		return service.donor(id);
	}

	@GetMapping("/donors/by-code")
	public Donor donorByCode(@RequestParam String code) {
		return service.donorByCode(code);
	}

	@DeleteMapping("/donors/{id}")
	public ResponseEntity<Void> retireDonor(@PathVariable Long id) {
		service.retireDonor(id);
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/donors/{id}/reactivate")
	public Donor reactivateDonor(@PathVariable Long id) {
		return service.reactivateDonor(id);
	}

	@GetMapping("/donors/{id}/recent-donations")
	public BloodBankService.Page<Donation> recentDonations(@PathVariable Long id,
			@RequestParam(defaultValue = "50") int limit, @RequestParam(defaultValue = "0") int offset,
			@RequestParam(defaultValue = "-donatedOn") String sort) {
		return service.recentDonationPage(id, limit, offset, sort);
	}

	@PutMapping("/donors/{id}")
	public Donor updateDonor(@PathVariable Long id, @Valid @RequestBody DonorUpdate request) {
		return service.updateDonor(id, request.displayName(), request.externalLastDonationDate());
	}

	@PostMapping("/donors")
	public ResponseEntity<Donor> createDonor(@Valid @RequestBody DonorRequest request) {
		Donor donor = new Donor();
		donor.setDonorCode(request.donorCode());
		donor.setDisplayName(request.displayName());
		donor.setBloodTypeCode(request.bloodTypeCode());
		Donor saved = service.createDonor(donor);
		return ResponseEntity.created(URI.create("/api/bloodbank/donors/" + saved.getId())).body(saved);
	}

	@GetMapping("/donations")
	public BloodBankService.Page<Donation> donations(@RequestParam(defaultValue = "50") int limit,
			@RequestParam(defaultValue = "0") int offset, @RequestParam(defaultValue = "-donatedOn") String sort) {
		return service.donationPage(limit, offset, sort);
	}

	@PostMapping("/donations")
	public ResponseEntity<Donation> createDonation(@Valid @RequestBody DonationRequest request) {
		Donation donation = new Donation();
		donation.setDonorId(request.donorId());
		donation.setDonatedOn(request.donatedOn());
		donation.setVolumeMl(request.volumeMl());
		donation.setResult(request.result());
		Donation saved = service.createDonation(donation);
		return ResponseEntity.created(URI.create("/api/bloodbank/donations/" + saved.getId())).body(saved);
	}

	@PostMapping("/donations/{id}/void")
	public ResponseEntity<Void> voidDonation(@PathVariable Long id) {
		service.voidDonation(id);
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/donations/{id}")
	public Donation updateDonation(@PathVariable Long id, @Valid @RequestBody DonationCorrection request) {
		Donation donation = new Donation();
		donation.setDonatedOn(request.donatedOn());
		donation.setVolumeMl(request.volumeMl());
		donation.setResult(request.result());
		return service.updateDonation(id, donation);
	}

	@GetMapping("/units")
	public BloodBankService.Page<BloodUnit> units(@RequestParam(required = false) String bloodTypeCode,
			@RequestParam(required = false) String status, @RequestParam(defaultValue = "50") int limit,
			@RequestParam(defaultValue = "0") int offset, @RequestParam(defaultValue = "id") String sort) {
		return service.unitPage(bloodTypeCode, status, limit, offset, sort);
	}

	@GetMapping("/units/{id}")
	public BloodUnit unit(@PathVariable Long id) {
		return service.requireUnit(id);
	}

	@GetMapping("/units/{id}/events")
	public BloodBankService.Page<UnitEvent> events(@PathVariable Long id, @RequestParam(defaultValue = "50") int limit,
			@RequestParam(defaultValue = "0") int offset, @RequestParam(defaultValue = "occurredAt") String sort) {
		return service.eventPage(id, limit, offset, sort);
	}

	@PostMapping("/units/{id}/quarantine")
	public BloodUnit quarantine(@PathVariable Long id, @Valid @RequestBody NoteRequest request) {
		return service.quarantineUnit(id, request.note());
	}

	@PostMapping("/units/{id}/mark-discard")
	public BloodUnit markDiscard(@PathVariable Long id, @Valid @RequestBody NoteRequest request) {
		return service.markUnitForDiscard(id, request.note());
	}

	@PostMapping("/units/{id}/discard")
	public BloodUnit discard(@PathVariable Long id, @Valid @RequestBody NoteRequest request) {
		return service.confirmDiscardUnit(id, request.note());
	}

	@PostMapping("/units/{id}/restore")
	public BloodUnit restore(@PathVariable Long id, @Valid @RequestBody NoteRequest request) {
		return service.restoreUnit(id, request.note());
	}

	@GetMapping("/surgery-rooms")
	public List<SurgeryRoom> surgeryRooms() {
		return service.surgeryRooms();
	}

	@PostMapping("/operations")
	public ResponseEntity<Operation> createOperation(@Valid @RequestBody OperationRequest request) {
		Operation operation = new Operation();
		operation.setOperationCode(request.operationCode());
		operation.setSurgeryRoomCode(request.surgeryRoomCode());
		operation.setScheduledAt(request.scheduledAt());
		operation.setRequestedBloodTypeCode(request.requestedBloodTypeCode());
		operation.setRequiredUnits(request.requiredUnits());
		Operation saved = service.createOperation(operation);
		return ResponseEntity.created(URI.create("/api/bloodbank/operations/" + saved.getId())).body(saved);
	}

	@PutMapping("/operations/{id}")
	public Operation updateOperation(@PathVariable Long id, @Valid @RequestBody OperationUpdate request) {
		return service.updateOperation(id, request.scheduledAt(), request.surgeryRoomCode(), request.requiredUnits());
	}

	@PostMapping("/operations/{id}/cancel")
	public Operation cancelOperation(@PathVariable Long id) {
		return service.cancelOperation(id);
	}

	@GetMapping("/operations")
	public BloodBankService.Page<Operation> operations(@RequestParam(defaultValue = "50") int limit,
			@RequestParam(defaultValue = "0") int offset, @RequestParam(defaultValue = "-scheduledAt") String sort) {
		return service.operationPage(limit, offset, sort);
	}

	@GetMapping("/operations/{id}/allocations")
	public BloodBankService.Page<BloodUnit> reservedUnits(@PathVariable Long id, @RequestParam(defaultValue = "50") int limit,
			@RequestParam(defaultValue = "0") int offset, @RequestParam(defaultValue = "id") String sort) {
		return service.allocationPage(id, limit, offset, sort);
	}

	@PostMapping("/operations/{id}/allocations")
	public BloodUnit allocate(@PathVariable Long id, @Valid @RequestBody AllocationRequest request) {
		return service.allocateUnit(id, request.unitId());
	}

	@PostMapping("/operations/{operationId}/allocations/{unitId}/release")
	public BloodUnit releaseAllocation(@PathVariable Long operationId, @PathVariable Long unitId) {
		return service.releaseAllocation(operationId, unitId);
	}

	@PostMapping("/operations/{id}/central-confirmation")
	public CentralConfirmation confirm(@PathVariable Long id) {
		return service.confirmCentralAuthority(id);
	}

	@PostMapping("/operations/{id}/closeout")
	public Operation closeout(@PathVariable Long id, @Valid @RequestBody CloseoutRequest request) {
		return service.closeOperation(id, request.transfusedUnitIds());
	}

	@PostMapping("/units/{id}/transfuse")
	public BloodUnit transfuse(@PathVariable Long id, @Valid @RequestBody TransfusionRequest request) {
		return service.transfuseUnit(id, request.operationId());
	}

	public record DonorRequest(@NotBlank @Size(max = 50) String donorCode,
							   @NotBlank @Size(max = 255) String displayName,
							   @NotBlank String bloodTypeCode) {}

	public record DonorUpdate(@NotBlank @Size(max = 255) String displayName,
							  LocalDate externalLastDonationDate) {}

	public record DonationRequest(@NotNull Long donorId, @NotNull LocalDate donatedOn,
								  @NotNull Integer volumeMl, @NotBlank String result) {}

	public record DonationCorrection(@NotNull LocalDate donatedOn, @NotNull Integer volumeMl,
									 @NotBlank String result) {}

	public record OperationRequest(@NotBlank @Size(max = 50) String operationCode,
								   @NotBlank String surgeryRoomCode,
								   @NotNull OffsetDateTime scheduledAt,
								   @NotBlank String requestedBloodTypeCode,
								   @NotNull Integer requiredUnits) {}

	public record OperationUpdate(@NotNull OffsetDateTime scheduledAt, @NotBlank String surgeryRoomCode,
								  @NotNull Integer requiredUnits) {}

	public record AllocationRequest(@NotNull Long unitId) {}

	public record TransfusionRequest(@NotNull Long operationId) {}

	public record NoteRequest(@NotBlank @Size(max = 500) String note) {}

	public record CloseoutRequest(@NotNull List<Long> transfusedUnitIds) {}
}

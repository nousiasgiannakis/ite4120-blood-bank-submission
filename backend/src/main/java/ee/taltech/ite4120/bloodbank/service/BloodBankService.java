package ee.taltech.ite4120.bloodbank.service;

import ee.taltech.ite4120.bloodbank.central.CentralAuthorityAdapter;
import ee.taltech.ite4120.bloodbank.central.CentralConfirmation;
import ee.taltech.ite4120.bloodbank.config.BloodBankConfig;
import ee.taltech.ite4120.bloodbank.config.BloodBankSettings;
import ee.taltech.ite4120.bloodbank.model.BloodUnit;
import ee.taltech.ite4120.bloodbank.model.Donation;
import ee.taltech.ite4120.bloodbank.model.Donor;
import ee.taltech.ite4120.bloodbank.model.Operation;
import ee.taltech.ite4120.bloodbank.model.SurgeryRoom;
import ee.taltech.ite4120.bloodbank.model.UnitEvent;
import ee.taltech.ite4120.bloodbank.repository.BloodBankRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.helex.commons.exception.ApiClientException;
import org.helex.commons.exception.ConflictException;
import org.helex.commons.exception.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BloodBankService {
	private static final Map<String, Set<String>> COMPATIBLE_UNITS = Map.ofEntries(
			Map.entry("O_NEG", Set.of("O_NEG")),
			Map.entry("O_POS", Set.of("O_NEG", "O_POS")),
			Map.entry("A_NEG", Set.of("O_NEG", "A_NEG")),
			Map.entry("A_POS", Set.of("O_NEG", "O_POS", "A_NEG", "A_POS")),
			Map.entry("B_NEG", Set.of("O_NEG", "B_NEG")),
			Map.entry("B_POS", Set.of("O_NEG", "O_POS", "B_NEG", "B_POS")),
			Map.entry("AB_NEG", Set.of("O_NEG", "A_NEG", "B_NEG", "AB_NEG")),
			Map.entry("AB_POS", Set.of("O_NEG", "O_POS", "A_NEG", "A_POS", "B_NEG", "B_POS", "AB_NEG", "AB_POS")));

	private final BloodBankRepository repository;
	private final CentralAuthorityAdapter centralAuthority;
	private final BloodBankSettings settings;

	public BloodBankService(BloodBankRepository repository, CentralAuthorityAdapter centralAuthority, BloodBankSettings settings) {
		this.repository = repository;
		this.centralAuthority = centralAuthority;
		this.settings = settings;
	}

	public BloodBankConfig configuration() {
		return settings.get();
	}

	@Transactional
	public BloodBankConfig updateConfiguration(BloodBankConfig config) {
		BloodBankConfig updated = settings.update(config);
		processExpiredUnits(updated.simulatedDate());
		return updated;
	}

	@Transactional
	public BloodBankConfig advanceClock(int days) {
		BloodBankConfig updated = settings.advance(days);
		processExpiredUnits(updated.simulatedDate());
		return updated;
	}

	@Transactional
	public BloodBankConfig resetClock() {
		return settings.resetClock();
	}

	public List<Donor> donors() {
		BloodBankConfig config = settings.get();
		return repository.donors().stream().map(donor -> {
			LocalDate lastDonationDate = donor.getLastDonationDate();
			long remainingDays = lastDonationDate == null ? 0
					: ChronoUnit.DAYS.between(config.simulatedDate(), lastDonationDate.plusDays(config.cooldownDays()));
			donor.setCooldownDaysRemaining((int) Math.max(0, remainingDays));
			return donor;
		}).toList();
	}

	public List<Donation> donations() {
		return repository.donations();
	}

	public List<Operation> operations() {
		return repository.operations().stream().map(this::addScheduleAssessment).toList();
	}

	public List<SurgeryRoom> surgeryRooms() {
		return repository.surgeryRooms();
	}

	public List<BloodUnit> reservedUnits(Long operationId) {
		requireOperation(operationId);
		return repository.activeAllocationUnitIds(operationId).stream().map(this::requireUnit).toList();
	}

	@Transactional
	public Donor createDonor(Donor donor) {
		if (donor.getDonorCode() == null || donor.getDonorCode().isBlank()) {
			throw new ApiClientException("donorCode is required");
		}
		if (donor.getDisplayName() == null || donor.getDisplayName().isBlank()) {
			throw new ApiClientException("displayName is required");
		}
		if (!repository.bloodTypeExists(donor.getBloodTypeCode())) {
			throw new ApiClientException("unknown bloodTypeCode: " + donor.getBloodTypeCode());
		}
		if (repository.loadDonorByCode(donor.getDonorCode()) != null) {
			throw new ConflictException("donor", "donorCode " + donor.getDonorCode() + " already exists");
		}
		return repository.insertDonor(donor);
	}

	@Transactional
	public Donation createDonation(Donation donation) {
		Donor donor = requireDonor(donation.getDonorId());
		validateDonation(donation);
		LocalDate lastDonationDate = repository.latestDonationDate(donor.getId());
		if (lastDonationDate != null
				&& settings.get().simulatedDate().isBefore(lastDonationDate.plusDays(settings.get().cooldownDays()))) {
			throw new ConflictException("donation", "donor is in cooldown until "
					+ lastDonationDate.plusDays(settings.get().cooldownDays()));
		}

			boolean lowVolume = donation.getVolumeMl() < settings.get().minimumDonationMl();
		if (lowVolume) {
			donation.setResult("LOW_VOLUME");
		}
		Donation saved = repository.insertDonation(donation);
		if ("ACCEPTED".equals(saved.getResult()) || "LOW_VOLUME".equals(saved.getResult())) {
			LocalDate expiresOn = saved.getDonatedOn().plusDays(settings.get().shelfLifeDays());
			String status = lowVolume ? "DISCARDED"
					: expiresOn.isAfter(settings.get().simulatedDate()) ? "AVAILABLE" : "TO_BE_DISCARDED";
			BloodUnit unit = repository.insertUnit(saved, donor.getBloodTypeCode(), status, settings.get().shelfLifeDays());
			repository.insertEvent(unit.getId(), "DONATED", null, "Donation recorded");
			if (lowVolume) {
				repository.insertEvent(unit.getId(), "LOW_VOLUME", null, "Collection below minimum; unit discarded");
				repository.insertEvent(unit.getId(), "DISCARDED", null, "Low-volume unit is not allocatable");
				repository.insertEvent(unit.getId(), "COOLDOWN_STARTED", null, "Donor cooldown started");
			} else if ("TO_BE_DISCARDED".equals(status)) {
				repository.insertEvent(unit.getId(), "EXPIRED", null, "Unit expired on " + unit.getExpiresOn());
			} else {
				repository.insertEvent(unit.getId(), "AVAILABLE", null, "Unit available for allocation");
			}
		}
		return saved;
	}

	public List<Donation> recentDonations(Long donorId) {
		requireDonor(donorId);
		LocalDate since = settings.get().simulatedDate().minusDays(settings.get().recentDonationWarningDays());
		return repository.recentDonations(donorId, since);
	}

	@Transactional
	public Donation updateDonation(Long id, Donation correction) {
		Donation existing = requireDonation(id);
		correction.setId(id);
		correction.setDonorId(existing.getDonorId());
		validateDonation(correction);
		if (correction.getVolumeMl() < settings.get().minimumDonationMl()) {
			correction.setResult("LOW_VOLUME");
		}

		BloodUnit unit = repository.loadUnitByDonation(id);
		if (unit != null && !existing.getResult().equals(correction.getResult())) {
			if ("RESERVED".equals(unit.getStatus()) || "TRANSFUSED".equals(unit.getStatus())
					|| repository.activeAllocationExists(unit.getId())) {
				throw new ConflictException("donation", "unit is reserved or transfused and cannot be changed");
			}
			if (!"AVAILABLE".equals(unit.getStatus()) && !"TO_BE_DISCARDED".equals(unit.getStatus())) {
				throw new ConflictException("donation", "unit lifecycle does not allow this correction");
			}
		}

		repository.updateDonation(correction);
		Donor donor = requireDonor(existing.getDonorId());
		if (unit == null && ("ACCEPTED".equals(correction.getResult()) || "LOW_VOLUME".equals(correction.getResult()))) {
			String status = "LOW_VOLUME".equals(correction.getResult()) ? "DISCARDED" : "AVAILABLE";
			unit = repository.insertUnit(correction, donor.getBloodTypeCode(), status, settings.get().shelfLifeDays());
			repository.insertEvent(unit.getId(), "DONATED", null, "Corrected donation now has a unit");
		} else if (unit != null) {
			LocalDate expiresOn = correction.getDonatedOn().plusDays(settings.get().shelfLifeDays());
			repository.updateUnitExpiry(unit.getId(), expiresOn);
			unit.setExpiresOn(expiresOn);
		}

		if (unit != null && "REJECTED".equals(correction.getResult()) && "AVAILABLE".equals(unit.getStatus())) {
			repository.setUnitStatus(unit.getId(), "TO_BE_DISCARDED");
			repository.insertEvent(unit.getId(), "TO_BE_DISCARDED", null, "Donation corrected to rejected; disposal pending");
		} else if (unit != null && "ACCEPTED".equals(correction.getResult()) && "TO_BE_DISCARDED".equals(unit.getStatus())) {
			if (!unit.getExpiresOn().isAfter(settings.get().simulatedDate())) {
				repository.setUnitStatus(unit.getId(), "TO_BE_DISCARDED");
				repository.insertEvent(unit.getId(), "EXPIRED", null, "Corrected unit is past its expiry date");
			} else {
				repository.setUnitStatus(unit.getId(), "AVAILABLE");
				repository.insertEvent(unit.getId(), "RESTORED", null, "Donation correction restored the same unit");
			}
		} else if (unit != null && "LOW_VOLUME".equals(correction.getResult()) && "AVAILABLE".equals(unit.getStatus())) {
			repository.setUnitStatus(unit.getId(), "DISCARDED");
			repository.insertEvent(unit.getId(), "LOW_VOLUME", null, "Corrected volume is below minimum");
			repository.insertEvent(unit.getId(), "DISCARDED", null, "Low-volume unit is not allocatable");
			repository.insertEvent(unit.getId(), "COOLDOWN_STARTED", null, "Donor cooldown started");
		} else if (unit != null && "LOW_VOLUME".equals(correction.getResult()) && "DISCARDED".equals(unit.getStatus())) {
			repository.insertEvent(unit.getId(), "LOW_VOLUME", null, "Corrected volume is below minimum");
			repository.insertEvent(unit.getId(), "DISCARDED", null, "Low-volume unit is not allocatable");
			repository.insertEvent(unit.getId(), "COOLDOWN_STARTED", null, "Donor cooldown started");
		} else if (unit != null && "ACCEPTED".equals(correction.getResult()) && "AVAILABLE".equals(unit.getStatus())) {
			repository.insertEvent(unit.getId(), "AVAILABLE", null, "Corrected donation remains available");
		}
		processExpiredUnits(settings.get().simulatedDate());
		return requireDonation(id);
	}

	@Transactional
	public Operation createOperation(Operation operation) {
		if (operation.getOperationCode() == null || operation.getOperationCode().isBlank()) {
			throw new ApiClientException("operationCode is required");
		}
		if (operation.getSurgeryRoomCode() == null || !repository.surgeryRoomExists(operation.getSurgeryRoomCode())) {
			throw new ApiClientException("surgeryRoomCode must be a known surgery room");
		}
		if (operation.getScheduledAt() == null || operation.getScheduledAt().toLocalDate().isBefore(settings.get().simulatedDate())) {
			throw new ApiClientException("scheduledAt must not be in the past according to simulated date");
		}
		if (!repository.bloodTypeExists(operation.getRequestedBloodTypeCode())) {
			throw new ApiClientException("unknown bloodTypeCode: " + operation.getRequestedBloodTypeCode());
		}
		if (operation.getRequiredUnits() == null || operation.getRequiredUnits() < 1 || operation.getRequiredUnits() > 10) {
			throw new ApiClientException("requiredUnits must be between 1 and 10");
		}
		if (repository.loadOperationByCode(operation.getOperationCode()) != null) {
			throw new ConflictException("operation", "operationCode " + operation.getOperationCode() + " already exists");
		}
		return addScheduleAssessment(repository.insertOperation(operation));
	}

	@Transactional
	public Operation updateOperation(Long id, OffsetDateTime scheduledAt, String surgeryRoomCode, Integer requiredUnits) {
		Operation operation = requireOperation(id);
		if (!"PLANNED".equals(operation.getStatus())) {
			throw new ConflictException("operation", "only a planned operation can be edited");
		}
		if (scheduledAt == null) {
			throw new ApiClientException("scheduledAt is required");
		}
		if (surgeryRoomCode == null || !repository.surgeryRoomExists(surgeryRoomCode)) {
			throw new ApiClientException("surgeryRoomCode must be a known surgery room");
		}
		if (requiredUnits == null) {
			throw new ApiClientException("requiredUnits is required");
		}
		if (requiredUnits < repository.activeAllocationUnitIds(id).size()) {
			throw new ConflictException("operation", "requiredUnits cannot be lower than active reservations");
		}
		if (requiredUnits < 1 || requiredUnits > 10) {
			throw new ApiClientException("requiredUnits must be between 1 and 10");
		}
		repository.updateOperation(id, scheduledAt, surgeryRoomCode, requiredUnits);
		return addScheduleAssessment(requireOperation(id));
	}

	@Transactional
	public Operation cancelOperation(Long id) {
		Operation operation = requireOperation(id);
		if (!"PLANNED".equals(operation.getStatus())) {
			throw new ConflictException("operation", "only a planned operation can be cancelled");
		}
		for (Long unitId : repository.activeAllocationUnitIds(id)) {
			BloodUnit unit = requireUnit(unitId);
			repository.cancelActiveAllocation(unitId);
			if (unit.getExpiresOn().isAfter(settings.get().simulatedDate())) {
				repository.setUnitStatus(unitId, "AVAILABLE");
				repository.insertEvent(unitId, "RETURNED", id, "Reservation released because operation was cancelled");
			} else {
				repository.setUnitStatus(unitId, "TO_BE_DISCARDED");
				repository.insertEvent(unitId, "EXPIRED", id, "Reserved unit expired before operation cancellation");
			}
		}
		repository.updateOperationStatus(id, "CANCELLED", null);
		return addScheduleAssessment(requireOperation(id));
	}

	@Transactional
	public BloodUnit allocateUnit(Long operationId, Long unitId) {
		Operation operation = requireOperation(operationId);
		BloodUnit unit = requireUnit(unitId);
		if (!compatible(operation.getRequestedBloodTypeCode(), unit.getBloodTypeCode())) {
			throw new ApiClientException("blood unit is incompatible with the operation");
		}
		if (!"PLANNED".equals(operation.getStatus())) {
			throw new ConflictException("operation", "units can only be allocated to a planned operation");
		}
		if (repository.activeAllocationExists(unitId)) {
			throw new ConflictException("blood-unit", "unit already allocated");
		}
		if (repository.activeAllocationUnitIds(operationId).size() >= operation.getRequiredUnits()) {
			throw new ConflictException("operation", "operation already has all required units allocated");
		}
		if (!unit.getExpiresOn().isAfter(settings.get().simulatedDate())) {
			throw new ConflictException("blood-unit", "unit has expired according to simulated date");
		}
		if (!"AVAILABLE".equals(unit.getStatus())) {
			throw new ConflictException("blood-unit", "unit is not available");
		}
		repository.insertAllocation(operationId, unitId);
		repository.setUnitStatus(unitId, "RESERVED");
		repository.insertEvent(unitId, "RESERVED", operationId, "Reserved for operation " + operation.getOperationCode());
		return requireUnit(unitId);
	}

	@Transactional
	public BloodUnit transfuseUnit(Long unitId, Long operationId) {
		Operation operation = requireOperation(operationId);
		BloodUnit unit = requireUnit(unitId);
		if (!repository.allocationForOperationExists(unitId, operationId)) {
			throw new ConflictException("blood-unit", "unit must be reserved for this operation before transfusion");
		}
		if (!"RESERVED".equals(unit.getStatus())) {
			throw new ConflictException("blood-unit", "unit must be reserved before transfusion");
		}
		repository.markAllocationUsed(unitId, operationId);
		repository.setUnitStatus(unitId, "TRANSFUSED");
		repository.insertEvent(unitId, "TRANSFUSED", operationId, "Transfused for operation " + operation.getOperationCode());
		return requireUnit(unitId);
	}

	public CentralConfirmation confirmCentralAuthority(Long operationId) {
		Operation operation = requireOperation(operationId);
		try {
			return centralAuthority.confirm(operation);
		} catch (ApiClientException e) {
			throw new ee.taltech.ite4120.bloodbank.central.CentralAuthorityUnavailableException("central authority unavailable");
		}
	}

	@Transactional
	public BloodUnit quarantineUnit(Long unitId, String note) {
		BloodUnit unit = requireUnit(unitId);
		if (!"AVAILABLE".equals(unit.getStatus()) && !"RESERVED".equals(unit.getStatus())) {
			throw new ConflictException("blood-unit", "only an available or reserved unit can be quarantined");
		}
		repository.cancelActiveAllocation(unitId);
		repository.setUnitStatus(unitId, "QUARANTINED");
		repository.insertEvent(unitId, "QUARANTINED", null, note);
		return requireUnit(unitId);
	}

	@Transactional
	public BloodUnit markUnitForDiscard(Long unitId, String note) {
		BloodUnit unit = requireUnit(unitId);
		if (!"QUARANTINED".equals(unit.getStatus())) {
			throw new ConflictException("blood-unit", "unit must be quarantined before disposal is scheduled");
		}
		repository.setUnitStatus(unitId, "TO_BE_DISCARDED");
		repository.insertEvent(unitId, "TO_BE_DISCARDED", null, note);
		return requireUnit(unitId);
	}

	@Transactional
	public BloodUnit confirmDiscardUnit(Long unitId, String note) {
		BloodUnit unit = requireUnit(unitId);
		if (!"TO_BE_DISCARDED".equals(unit.getStatus())) {
			throw new ConflictException("blood-unit", "unit must be marked to be discarded before disposal is confirmed");
		}
		repository.setUnitStatus(unitId, "DISCARDED");
		repository.insertEvent(unitId, "DISCARD_CONFIRMED", null, note);
		return requireUnit(unitId);
	}

	@Transactional
	public BloodUnit discardUnit(Long unitId, String note) {
		BloodUnit unit = requireUnit(unitId);
		if (!"AVAILABLE".equals(unit.getStatus())) {
			throw new ConflictException("blood-unit", "only an available unit can be marked for disposal");
		}
		repository.setUnitStatus(unitId, "TO_BE_DISCARDED");
		repository.insertEvent(unitId, "TO_BE_DISCARDED", null, note);
		return requireUnit(unitId);
	}

	@Transactional
	public BloodUnit restoreUnit(Long unitId, String note) {
		BloodUnit unit = requireUnit(unitId);
		if (!"TO_BE_DISCARDED".equals(unit.getStatus()) && !"QUARANTINED".equals(unit.getStatus())) {
			throw new ConflictException("blood-unit", "only a quarantined or pending-disposal unit can be restored");
		}
		if (!unit.getExpiresOn().isAfter(settings.get().simulatedDate())) {
			throw new ConflictException("blood-unit", "expired units cannot be restored");
		}
		repository.setUnitStatus(unitId, "AVAILABLE");
		repository.insertEvent(unitId, "RESTORED", null, note);
		return requireUnit(unitId);
	}

	@Transactional
	public Operation closeOperation(Long operationId, List<Long> transfusedUnitIds) {
		Operation operation = requireOperation(operationId);
		if (!"PLANNED".equals(operation.getStatus())) {
			throw new ConflictException("operation", "operation is not open for closeout");
		}
		if (operation.getScheduledAt().toLocalDate().isAfter(settings.get().simulatedDate())) {
			throw new ConflictException("operation", "future operation cannot be completed before its scheduled date; reschedule or cancel it");
		}
		if (transfusedUnitIds == null || transfusedUnitIds.stream().distinct().count() != transfusedUnitIds.size()) {
			throw new ApiClientException("transfused unit selection must be provided without duplicates");
		}
		List<Long> reserved = repository.activeAllocationUnitIds(operationId);
		if (!reserved.containsAll(transfusedUnitIds)) {
			throw new ApiClientException("every transfused unit must be actively reserved for this operation");
		}
		for (Long unitId : reserved) {
			BloodUnit unit = requireUnit(unitId);
			if (transfusedUnitIds.contains(unitId)) {
				repository.markAllocationUsed(unitId, operationId);
				repository.setUnitStatus(unitId, "TRANSFUSED");
				repository.insertEvent(unitId, "TRANSFUSED", operationId, "Transfused at operation closeout");
			} else {
				repository.cancelActiveAllocation(unitId);
				if (unit.getExpiresOn().isAfter(settings.get().simulatedDate())) {
					repository.setUnitStatus(unitId, "AVAILABLE");
					repository.insertEvent(unitId, "RETURNED", operationId, "Unused unit returned to inventory");
				} else {
					repository.setUnitStatus(unitId, "TO_BE_DISCARDED");
					repository.insertEvent(unitId, "EXPIRED", operationId, "Unused unit expired before closeout");
				}
			}
		}
		OffsetDateTime completedAt = settings.get().simulatedDate().atTime(12, 0).atOffset(OffsetDateTime.now().getOffset());
		repository.updateOperationStatus(operationId, "COMPLETED", completedAt);
		return addScheduleAssessment(requireOperation(operationId));
	}

	private void processExpiredUnits(LocalDate date) {
		for (Long unitId : repository.unitsToExpire(date)) {
			repository.cancelActiveAllocation(unitId);
			repository.setUnitStatus(unitId, "TO_BE_DISCARDED");
			repository.insertEvent(unitId, "EXPIRED", null, "Unit expired on " + requireUnit(unitId).getExpiresOn());
		}
	}

	public List<BloodUnit> searchUnits(String bloodTypeCode, String status) {
		LocalDate today = settings.get().simulatedDate();
		return repository.searchUnits(bloodTypeCode, status).stream()
				.sorted(java.util.Comparator.comparingInt((BloodUnit unit) -> inventoryPriority(unit, today))
						.thenComparing(BloodUnit::getUnitCode))
				.toList();
	}

	private int inventoryPriority(BloodUnit unit, LocalDate today) {
		if ("AVAILABLE".equals(unit.getStatus())) return 0;
		if ("RESERVED".equals(unit.getStatus())) return 1;
		if (("QUARANTINED".equals(unit.getStatus()) || "TO_BE_DISCARDED".equals(unit.getStatus()))
				&& unit.getExpiresOn().isAfter(today)) return 2;
		return 3;
	}

	public BloodUnit requireUnit(Long id) {
		BloodUnit unit = repository.loadUnit(id);
		if (unit == null) {
			throw new NotFoundException("blood unit " + id + " not found");
		}
		return unit;
	}

	public BloodUnit requireUnitByDonation(Long donationId) {
		BloodUnit unit = repository.loadUnitByDonation(donationId);
		if (unit == null) {
			throw new NotFoundException("blood unit for donation " + donationId + " not found");
		}
		return unit;
	}

	public Operation requireOperation(Long id) {
		Operation operation = repository.loadOperation(id);
		if (operation == null) {
			throw new NotFoundException("operation " + id + " not found");
		}
		return addScheduleAssessment(operation);
	}

	private Operation addScheduleAssessment(Operation operation) {
		LocalDate today = settings.get().simulatedDate();
		int daysFromToday = Math.toIntExact(ChronoUnit.DAYS.between(today, operation.getScheduledAt().toLocalDate()));
		operation.setDaysFromToday(daysFromToday);
		if ("CANCELLED".equals(operation.getStatus())) {
			operation.setScheduleAssessment("CANCELLED");
		} else if ("COMPLETED".equals(operation.getStatus())) {
			LocalDate completedDate = operation.getCompletedAt().toLocalDate();
			int comparison = completedDate.compareTo(operation.getOriginalScheduledAt().toLocalDate());
			operation.setScheduleAssessment(comparison < 0 ? "EXPEDITED" : comparison > 0 ? "DELAYED" : "ON_TIME");
		} else if (operation.getScheduledAt().toLocalDate().isBefore(today)
				|| operation.getScheduledAt().isAfter(operation.getOriginalScheduledAt())) {
			operation.setScheduleAssessment("DELAYED");
		} else if (operation.getScheduledAt().isBefore(operation.getOriginalScheduledAt())) {
			operation.setScheduleAssessment("EXPEDITED");
		} else {
			operation.setScheduleAssessment(daysFromToday == 0 ? "TODAY" : "UPCOMING");
		}
		return operation;
	}

	public List<UnitEvent> events(Long unitId) {
		requireUnit(unitId);
		return repository.events(unitId);
	}

	private Donor requireDonor(Long id) {
		Donor donor = repository.loadDonor(id);
		if (donor == null) {
			throw new NotFoundException("donor " + id + " not found");
		}
		return donor;
	}

	private Donation requireDonation(Long id) {
		Donation donation = repository.loadDonation(id);
		if (donation == null) {
			throw new NotFoundException("donation " + id + " not found");
		}
		return donation;
	}

	private void validateDonation(Donation donation) {
		if (donation.getDonatedOn() == null || donation.getDonatedOn().isAfter(settings.get().simulatedDate())) {
			throw new ApiClientException("donatedOn must not be after simulatedDate");
		}
		if (donation.getVolumeMl() == null || donation.getVolumeMl() < 1
				|| donation.getVolumeMl() > settings.get().maximumDonationMl()) {
			throw new ApiClientException("volumeMl must be between 1 and " + settings.get().maximumDonationMl());
		}
		if (!"ACCEPTED".equals(donation.getResult()) && !"REJECTED".equals(donation.getResult())) {
			throw new ApiClientException("result must be ACCEPTED or REJECTED");
		}
	}

	private boolean compatible(String recipient, String unit) {
		Set<String> compatible = COMPATIBLE_UNITS.get(recipient);
		return compatible != null && compatible.contains(unit);
	}
}

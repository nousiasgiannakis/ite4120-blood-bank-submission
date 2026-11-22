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
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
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
		settings.lockForUpdate();
		BloodBankConfig updated = settings.update(config);
		processExpiredUnits(updated.simulatedDate());
		return updated;
	}

	@Transactional
	public BloodBankConfig advanceClock(int days) {
		settings.lockForUpdate();
		BloodBankConfig updated = settings.advance(days);
		processExpiredUnits(updated.simulatedDate());
		return updated;
	}

	@Transactional
	public BloodBankConfig resetClock() {
		settings.lockForUpdate();
		return settings.resetClock();
	}

	public List<Donor> donors() {
		return repository.donors().stream().map(this::addCooldown).toList();
	}

	public record PageMeta(int total, int limit, int offset) {}
	public record Page<T>(List<T> data, PageMeta meta) {}

	@Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
	public Page<Donor> donorPage(String text, boolean includeRetired, int limit, int offset, String sort) {
		if (limit < 1 || limit > 100 || offset < 0) throw new ApiClientException("limit must be 1..100 and offset must be non-negative");
		String key = sort.startsWith("-") ? sort.substring(1) : sort;
		String column = switch (key) {
			case "donorCode" -> "d.donor_code";
			case "displayName" -> "d.display_name";
			case "bloodTypeCode" -> "d.blood_type_code";
			default -> throw new ApiClientException("unknown donor sort key: " + sort);
		};
		String pattern = "%" + (text == null ? "" : text.toLowerCase(java.util.Locale.ROOT)) + "%";
		int count = repository.countDonors(pattern, includeRetired);
		List<Donor> page = repository.donorPage(pattern, includeRetired, column + (sort.startsWith("-") ? " desc" : " asc"), limit, offset)
				.stream().map(this::addCooldown).toList();
		return new Page<>(page, new PageMeta(count, limit, offset));
	}

	private Donor addCooldown(Donor donor) {
		BloodBankConfig config = settings.get();
		LocalDate lastDonationDate = donor.getLastDonationDate();
		long remainingDays = lastDonationDate == null ? 0
				: ChronoUnit.DAYS.between(config.simulatedDate(), lastDonationDate.plusDays(config.cooldownDays()));
		donor.setCooldownDaysRemaining((int) Math.max(0, remainingDays));
		return donor;
	}

	private <T> Page<T> page(List<T> records, int limit, int offset, String sort,
			Map<String, Comparator<T>> orders, Comparator<T> tieBreaker) {
		if (limit < 1 || limit > 100 || offset < 0) throw new ApiClientException("limit must be 1..100 and offset must be non-negative");
		String key = sort.startsWith("-") ? sort.substring(1) : sort;
		Comparator<T> order = orders.get(key);
		if (order == null) throw new ApiClientException("unknown sort key: " + sort);
		if (sort.startsWith("-")) order = order.reversed();
		List<T> sorted = records.stream().sorted(order.thenComparing(tieBreaker)).toList();
		int start = Math.min(offset, sorted.size());
		int end = (int) Math.min((long) start + limit, sorted.size());
		return new Page<>(sorted.subList(start, end), new PageMeta(sorted.size(), limit, offset));
	}

	public Page<Donation> donationPage(int limit, int offset, String sort) {
		return page(donations(), limit, offset, sort, Map.of(
				"donatedOn", Comparator.comparing(Donation::getDonatedOn),
				"id", Comparator.comparing(Donation::getId)), Comparator.comparing(Donation::getId));
	}

	public Page<Donation> recentDonationPage(Long donorId, int limit, int offset, String sort) {
		return page(recentDonations(donorId), limit, offset, sort, Map.of(
				"donatedOn", Comparator.comparing(Donation::getDonatedOn),
				"id", Comparator.comparing(Donation::getId)), Comparator.comparing(Donation::getId));
	}

	public Page<BloodUnit> unitPage(String type, String status, int limit, int offset, String sort) {
		if (type != null && !repository.bloodTypeExists(type)) throw new ApiClientException("unknown bloodTypeCode: " + type);
		if (status != null && !Set.of("AVAILABLE", "RESERVED", "TRANSFUSED", "QUARANTINED", "TO_BE_DISCARDED", "DISCARDED").contains(status))
			throw new ApiClientException("unknown unit status: " + status);
		return page(searchUnits(type, status), limit, offset, sort, Map.of(
				"unitCode", Comparator.comparing(BloodUnit::getUnitCode),
				"expiresOn", Comparator.comparing(BloodUnit::getExpiresOn),
				"id", Comparator.comparing(BloodUnit::getId)), Comparator.comparing(BloodUnit::getId));
	}

	public Page<Operation> operationPage(int limit, int offset, String sort) {
		return page(operations(), limit, offset, sort, Map.of(
				"operationCode", Comparator.comparing(Operation::getOperationCode),
				"scheduledAt", Comparator.comparing(Operation::getScheduledAt),
				"id", Comparator.comparing(Operation::getId)), Comparator.comparing(Operation::getId));
	}

	public Page<BloodUnit> allocationPage(Long id, int limit, int offset, String sort) {
		return page(reservedUnits(id), limit, offset, sort, Map.of(
				"unitCode", Comparator.comparing(BloodUnit::getUnitCode),
				"id", Comparator.comparing(BloodUnit::getId)), Comparator.comparing(BloodUnit::getId));
	}

	public Page<UnitEvent> eventPage(Long id, int limit, int offset, String sort) {
		return page(events(id), limit, offset, sort, Map.of(
				"occurredAt", Comparator.comparing(UnitEvent::getOccurredAt),
				"id", Comparator.comparing(UnitEvent::getId)), Comparator.comparing(UnitEvent::getId));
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
		settings.lockForMutation();
		if (donor.getDonorCode() == null || donor.getDonorCode().isBlank()) {
			throw new ApiClientException("donorCode is required");
		}
		if (donor.getDisplayName() == null || donor.getDisplayName().isBlank()) {
			throw new ApiClientException("displayName is required");
		}
		if (!repository.bloodTypeExists(donor.getBloodTypeCode())) {
			throw new ApiClientException("unknown bloodTypeCode: " + donor.getBloodTypeCode());
		}
		repository.lockDonorCode(donor.getDonorCode());
		if (!repository.donorsByCode(donor.getDonorCode()).isEmpty()) {
			throw new ConflictException("donor", "donorCode " + donor.getDonorCode() + " already exists");
		}
		Donor saved = repository.insertDonor(donor);
		return donor(saved.getId());
	}

	public Donor donor(Long id) {
		return addCooldown(requireDonor(id));
	}

	public Donor donorByCode(String code) {
		List<Donor> matches = repository.donorsByCode(code);
		if (matches.size() > 1) throw new ConflictException("donor", "donorCode is ambiguous; resolve duplicate records first");
		if (matches.isEmpty()) throw new NotFoundException("donor code not found");
		return addCooldown(requireHistoricalDonor(matches.getFirst().getId()));
	}

	@Transactional
	public void retireDonor(Long id) {
		settings.lockForMutation();
		repository.lockDonor(id);
		requireDonor(id);
		if (!repository.setDonorStatus(id, "A", "C")) throw new NotFoundException("donor " + id + " not found");
	}

	@Transactional
	public Donor reactivateDonor(Long id) {
		settings.lockForMutation();
		Donor initial = requireHistoricalDonor(id);
		repository.lockDonorCode(initial.getDonorCode());
		repository.lockDonor(id);
		Donor donor = requireHistoricalDonor(id);
		if (repository.donorsByCode(donor.getDonorCode()).size() != 1) {
			throw new ConflictException("donor", "donorCode is ambiguous; resolve duplicate records first");
		}
		if (!repository.setDonorStatus(id, "C", "A")) throw new ConflictException("donor", "donor is already active");
		return donor(id);
	}

	@Transactional
	public Donation createDonation(Donation donation) {
		settings.lockForMutation();
		requireDonor(donation.getDonorId());
		repository.lockDonor(donation.getDonorId());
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
					: expiresOn.isAfter(settings.get().simulatedDate()) ? "QUARANTINED" : "TO_BE_DISCARDED";
			BloodUnit unit = repository.insertUnit(saved, donor.getBloodTypeCode(), status, settings.get().shelfLifeDays());
			repository.insertEvent(unit.getId(), "DONATED", null, "Donation recorded");
			if (lowVolume) {
				repository.insertEvent(unit.getId(), "LOW_VOLUME", null, "Collection below minimum; unit discarded");
				repository.insertEvent(unit.getId(), "DISCARDED", null, "Low-volume unit is not allocatable");
				repository.insertEvent(unit.getId(), "COOLDOWN_STARTED", null, "Donor cooldown started");
			} else if ("TO_BE_DISCARDED".equals(status)) {
				repository.insertEvent(unit.getId(), "EXPIRED", null, "Unit expired on " + unit.getExpiresOn());
			} else {
				repository.insertEvent(unit.getId(), "QUARANTINED", null, "Newly accepted unit awaits testing");
			}
		}
		return saved;
	}

	public List<Donation> recentDonations(Long donorId) {
		requireHistoricalDonor(donorId);
		LocalDate since = settings.get().simulatedDate().minusDays(settings.get().recentDonationWarningDays());
		return repository.recentDonations(donorId, since);
	}

	@Transactional
	public Donor updateDonor(Long id, String displayName, LocalDate externalLastDonationDate) {
		settings.lockForMutation();
		requireDonor(id);
		repository.lockDonor(id);
		requireDonor(id);
		if (displayName == null || displayName.isBlank()) {
			throw new ApiClientException("displayName is required");
		}
		if (externalLastDonationDate != null && externalLastDonationDate.isAfter(settings.get().simulatedDate())) {
			throw new ApiClientException("externalLastDonationDate must not be after simulatedDate");
		}
		repository.updateDonor(id, displayName, externalLastDonationDate);
		return addCooldown(repository.loadDonor(id));
	}

	@Transactional
	public void voidDonation(Long id) {
		settings.lockForMutation();
		Donation donation = repository.loadDonationIncludingVoided(id);
		if (donation == null) {
			throw new NotFoundException("donation " + id + " not found");
		}
		repository.lockDonor(donation.getDonorId());
		repository.lockDonation(id);
		if (repository.isDonationVoided(id)) {
			throw new ConflictException("donation", "donation has already been voided");
		}
		BloodUnit unit = repository.loadUnitByDonation(id);
		if (unit != null) {
			repository.lockUnit(unit.getId());
			unit = requireUnit(unit.getId());
			if ("RESERVED".equals(unit.getStatus()) || repository.activeAllocationExists(unit.getId())) {
				throw new ConflictException("donation", "a donation with a reserved unit cannot be voided");
			}
			if ("TRANSFUSED".equals(unit.getStatus()) || "DISCARDED".equals(unit.getStatus())
					|| repository.unitHasEvent(unit.getId(), "TRANSFUSED")
					|| repository.unitHasEvent(unit.getId(), "DISCARD_CONFIRMED")) {
				throw new ConflictException("donation", "a donation with a transfused or physically discarded unit cannot be voided");
			}
		}
		repository.insertDonationVoidEvent(id);
	}

	@Transactional
	public Donation updateDonation(Long id, Donation correction) {
		settings.lockForMutation();
		Donation initial = requireDonation(id);
		repository.lockDonor(initial.getDonorId());
		repository.lockDonation(id);
		Donation existing = requireDonation(id);
		correction.setId(id);
		correction.setDonorId(existing.getDonorId());
		validateDonation(correction);
		if (correction.getVolumeMl() < settings.get().minimumDonationMl()) {
			correction.setResult("LOW_VOLUME");
		}

		BloodUnit unit = repository.loadUnitByDonation(id);
		if (unit != null) {
			repository.lockUnit(unit.getId());
			unit = requireUnit(unit.getId());
		}
		boolean resultChanged = !existing.getResult().equals(correction.getResult());
		boolean reserved = unit != null && ("RESERVED".equals(unit.getStatus()) || repository.activeAllocationExists(unit.getId()));
		if (resultChanged && reserved) {
			throw new ConflictException("donation", "unit is reserved and cannot change result");
		}
		if (unit != null && resultChanged && ("TRANSFUSED".equals(unit.getStatus())
				|| repository.unitHasEvent(unit.getId(), "TRANSFUSED"))) {
			throw new ConflictException("donation", "transfused unit cannot be changed");
		}
		if (unit != null && resultChanged && "DISCARDED".equals(unit.getStatus())
				&& (repository.unitHasEvent(unit.getId(), "DISCARD_CONFIRMED")
						|| !repository.unitHasEvent(unit.getId(), "LOW_VOLUME"))) {
			throw new ConflictException("donation", "physically discarded unit cannot be corrected");
		}
		LocalDate expiresOn = correction.getDonatedOn().plusDays(settings.get().shelfLifeDays());
		if (unit != null && reserved && "ACCEPTED".equals(correction.getResult())) {
			if (!expiresOn.isAfter(settings.get().simulatedDate())) {
				throw new ConflictException("donation", "correction would make the reserved unit expire on or before simulated date");
			}
			LocalDate operationDate = repository.activeAllocationOperationDate(unit.getId());
			if (operationDate != null && !expiresOn.isAfter(operationDate)) {
				throw new ConflictException("donation", "correction would invalidate the reserved unit for its operation date");
			}
		}

		repository.updateDonation(correction);
		Donor donor = requireHistoricalDonor(existing.getDonorId());
		boolean accepted = "ACCEPTED".equals(correction.getResult());
		boolean lowVolume = "LOW_VOLUME".equals(correction.getResult());
		boolean newlyAccepted = accepted && !"ACCEPTED".equals(existing.getResult());
		if (unit == null && (accepted || lowVolume)) {
			String status = lowVolume ? "DISCARDED"
					: expiresOn.isAfter(settings.get().simulatedDate()) ? "QUARANTINED" : "TO_BE_DISCARDED";
			unit = repository.insertUnit(correction, donor.getBloodTypeCode(), status, settings.get().shelfLifeDays());
			repository.insertEvent(unit.getId(), "DONATED", null, "Corrected donation now has a unit");
		} else if (unit != null) {
			repository.updateUnitExpiry(unit.getId(), expiresOn);
			unit.setExpiresOn(expiresOn);
		}

		if (unit != null && newlyAccepted && "DISCARDED".equals(unit.getStatus())) {
			repository.setUnitStatus(unit.getId(), expiresOn.isAfter(settings.get().simulatedDate()) ? "QUARANTINED" : "TO_BE_DISCARDED");
			unit.setStatus(expiresOn.isAfter(settings.get().simulatedDate()) ? "QUARANTINED" : "TO_BE_DISCARDED");
		}
		if (unit != null && "REJECTED".equals(correction.getResult())
				&& !"TO_BE_DISCARDED".equals(unit.getStatus()) && !"DISCARDED".equals(unit.getStatus())) {
			repository.setUnitStatus(unit.getId(), "TO_BE_DISCARDED");
			unit.setStatus("TO_BE_DISCARDED");
			repository.insertEvent(unit.getId(), "TO_BE_DISCARDED", null, "Donation corrected to rejected; disposal pending");
		} else if (unit != null && lowVolume && !"DISCARDED".equals(unit.getStatus())) {
			repository.setUnitStatus(unit.getId(), "DISCARDED");
			unit.setStatus("DISCARDED");
			repository.insertEvent(unit.getId(), "LOW_VOLUME", null, "Corrected volume is below minimum");
			repository.insertEvent(unit.getId(), "DISCARDED", null, "Low-volume unit is not allocatable");
			repository.insertEvent(unit.getId(), "COOLDOWN_STARTED", null, "Donor cooldown started");
		} else if (unit != null && newlyAccepted) {
			if ("QUARANTINED".equals(unit.getStatus())) {
				repository.insertEvent(unit.getId(), "QUARANTINED", null, "Corrected accepted unit awaits testing");
			} else if ("TO_BE_DISCARDED".equals(unit.getStatus()) && !expiresOn.isAfter(settings.get().simulatedDate())) {
				repository.insertEvent(unit.getId(), "EXPIRED", null, "Corrected unit is past its expiry date");
			}
		} else if (unit != null && accepted) {
			repository.insertEvent(unit.getId(), "DONATION_CORRECTED", null, "Donation details corrected; unit lifecycle preserved");
		}
		processExpiredUnits(settings.get().simulatedDate());
		return requireDonation(id);
	}

	@Transactional
	public Operation createOperation(Operation operation) {
		settings.lockForMutation();
		if (operation.getOperationCode() == null || operation.getOperationCode().isBlank()) {
			throw new ApiClientException("operationCode is required");
		}
		if (operation.getSurgeryRoomCode() == null || !repository.surgeryRoomExists(operation.getSurgeryRoomCode())) {
			throw new ApiClientException("surgeryRoomCode must be a known surgery room");
		}
		if (operation.getScheduledAt() == null || operationDate(operation.getScheduledAt()).isBefore(settings.get().simulatedDate())) {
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
		settings.lockForMutation();
		repository.lockOperation(id);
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
		List<Long> reservedUnitIds = repository.lockActiveAllocationUnitIds(id);
		if (requiredUnits < reservedUnitIds.size()) {
			throw new ConflictException("operation", "requiredUnits cannot be lower than active reservations");
		}
		if (requiredUnits < 1 || requiredUnits > 10) {
			throw new ApiClientException("requiredUnits must be between 1 and 10");
		}
		repository.updateOperation(id, scheduledAt, surgeryRoomCode, requiredUnits);
		LocalDate operationDate = operationDate(scheduledAt);
		for (Long unitId : reservedUnitIds) {
			BloodUnit unit = requireUnit(unitId);
			if (!unit.getExpiresOn().isAfter(operationDate)) {
				repository.cancelActiveAllocation(unitId);
				if (unit.getExpiresOn().isAfter(settings.get().simulatedDate())) {
					repository.setUnitStatus(unitId, "AVAILABLE");
					repository.insertEvent(unitId, "RETURNED", id, "Reservation released because the operation was rescheduled beyond unit expiry");
				} else {
					repository.setUnitStatus(unitId, "TO_BE_DISCARDED");
					repository.insertEvent(unitId, "EXPIRED", id, "Reservation released because the unit expired before the rescheduled operation");
				}
			}
		}
		return addScheduleAssessment(requireOperation(id));
	}

	@Transactional
	public Operation cancelOperation(Long id) {
		settings.lockForMutation();
		repository.lockOperation(id);
		Operation operation = requireOperation(id);
		if (!"PLANNED".equals(operation.getStatus())) {
			throw new ConflictException("operation", "only a planned operation can be cancelled");
		}
		for (Long unitId : repository.lockActiveAllocationUnitIds(id)) {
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
		settings.lockForMutation();
		repository.lockOperation(operationId);
		Operation operation = requireOperation(operationId);
		repository.lockUnit(unitId);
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
			throw new ConflictException("blood-unit", "unit expiry must be after simulated date");
		}
		if (!unit.getExpiresOn().isAfter(operationDate(operation.getScheduledAt()))) {
			throw new ConflictException("blood-unit", "unit expiry must be after operation date");
		}
		if (!"AVAILABLE".equals(unit.getStatus())) {
			throw new ConflictException("blood-unit", "unit is not available");
		}
		if (repository.unitBelongsToVoidedDonation(unitId)) {
			throw new ConflictException("blood-unit", "unit from a voided donation cannot be allocated");
		}
		if (!repository.reserveAvailableUnit(unitId)) {
			throw new ConflictException("blood-unit", "unit is no longer available");
		}
		repository.insertAllocation(operationId, unitId);
		repository.insertEvent(unitId, "RESERVED", operationId, "Reserved for operation " + operation.getOperationCode());
		return requireUnit(unitId);
	}

	@Transactional
	public BloodUnit releaseAllocation(Long operationId, Long unitId) {
		settings.lockForMutation();
		repository.lockOperation(operationId);
		Operation operation = requireOperation(operationId);
		repository.lockUnit(unitId);
		BloodUnit unit = requireUnit(unitId);
		if (!"PLANNED".equals(operation.getStatus())) {
			throw new ConflictException("operation", "only a planned operation can release a reservation");
		}
		if (!repository.allocationForOperationExists(unitId, operationId) || !"RESERVED".equals(unit.getStatus())) {
			throw new ConflictException("blood-unit", "unit is not reserved for this operation");
		}
		repository.cancelActiveAllocation(unitId);
		if (unit.getExpiresOn().isAfter(settings.get().simulatedDate())) {
			repository.setUnitStatus(unitId, "AVAILABLE");
			repository.insertEvent(unitId, "RETURNED", operationId, "Reservation released by staff");
		} else {
			repository.setUnitStatus(unitId, "TO_BE_DISCARDED");
			repository.insertEvent(unitId, "EXPIRED", operationId, "Reserved unit expired before release");
		}
		return requireUnit(unitId);
	}

	@Transactional
	public BloodUnit transfuseUnit(Long unitId, Long operationId) {
		settings.lockForMutation();
		repository.lockOperation(operationId);
		Operation operation = requireOperation(operationId);
		repository.lockUnit(unitId);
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
		return centralAuthority.confirm(operation);
	}

	@Transactional
	public BloodUnit quarantineUnit(Long unitId, String note) {
		settings.lockForMutation();
		repository.lockUnit(unitId);
		BloodUnit unit = requireUnit(unitId);
		if (repository.unitBelongsToVoidedDonation(unitId)) {
			throw new ConflictException("blood-unit", "voided donation units cannot be changed");
		}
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
		settings.lockForMutation();
		repository.lockUnit(unitId);
		BloodUnit unit = requireUnit(unitId);
		if (repository.unitBelongsToVoidedDonation(unitId)) {
			throw new ConflictException("blood-unit", "voided donation units cannot be changed");
		}
		if (!"QUARANTINED".equals(unit.getStatus())) {
			throw new ConflictException("blood-unit", "unit must be quarantined before disposal is scheduled");
		}
		repository.setUnitStatus(unitId, "TO_BE_DISCARDED");
		repository.insertEvent(unitId, "TO_BE_DISCARDED", null, note);
		return requireUnit(unitId);
	}

	@Transactional
	public BloodUnit confirmDiscardUnit(Long unitId, String note) {
		settings.lockForMutation();
		repository.lockUnit(unitId);
		BloodUnit unit = requireUnit(unitId);
		if (repository.unitBelongsToVoidedDonation(unitId)) {
			throw new ConflictException("blood-unit", "voided donation units cannot be changed");
		}
		if (!"TO_BE_DISCARDED".equals(unit.getStatus())) {
			throw new ConflictException("blood-unit", "unit must be marked to be discarded before disposal is confirmed");
		}
		repository.setUnitStatus(unitId, "DISCARDED");
		repository.insertEvent(unitId, "DISCARD_CONFIRMED", null, note);
		return requireUnit(unitId);
	}

	@Transactional
	public BloodUnit discardUnit(Long unitId, String note) {
		settings.lockForMutation();
		repository.lockUnit(unitId);
		BloodUnit unit = requireUnit(unitId);
		if (repository.unitBelongsToVoidedDonation(unitId)) {
			throw new ConflictException("blood-unit", "voided donation units cannot be changed");
		}
		if (!"AVAILABLE".equals(unit.getStatus())) {
			throw new ConflictException("blood-unit", "only an available unit can be marked for disposal");
		}
		repository.setUnitStatus(unitId, "TO_BE_DISCARDED");
		repository.insertEvent(unitId, "TO_BE_DISCARDED", null, note);
		return requireUnit(unitId);
	}

	@Transactional
	public BloodUnit restoreUnit(Long unitId, String note) {
		settings.lockForMutation();
		repository.lockUnit(unitId);
		BloodUnit unit = requireUnit(unitId);
		if (repository.unitBelongsToVoidedDonation(unitId)) {
			throw new ConflictException("blood-unit", "voided donation units cannot be restored");
		}
		if (!"TO_BE_DISCARDED".equals(unit.getStatus()) && !"QUARANTINED".equals(unit.getStatus())) {
			throw new ConflictException("blood-unit", "only a quarantined or pending-disposal unit can be restored");
		}
		Donation donation = requireDonation(unit.getDonationId());
		if (!"ACCEPTED".equals(donation.getResult())) {
			String result = "LOW_VOLUME".equals(donation.getResult()) ? "low-volume" : "rejected";
			throw new ConflictException("blood-unit", result + " donation units cannot be released");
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
		settings.lockForMutation();
		repository.lockOperation(operationId);
		Operation operation = requireOperation(operationId);
		if (!"PLANNED".equals(operation.getStatus())) {
			throw new ConflictException("operation", "operation is not open for closeout");
		}
		if (operationDate(operation.getScheduledAt()).isAfter(settings.get().simulatedDate())) {
			throw new ConflictException("operation", "future operation cannot be completed before its scheduled date; reschedule or cancel it");
		}
		if (transfusedUnitIds == null || transfusedUnitIds.stream().distinct().count() != transfusedUnitIds.size()) {
			throw new ApiClientException("transfused unit selection must be provided without duplicates");
		}
		List<Long> reserved = repository.lockActiveAllocationUnitIds(operationId);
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
		OffsetDateTime completedAt = settings.get().simulatedDate().atTime(12, 0).atOffset(ZoneOffset.UTC);
		repository.updateOperationStatus(operationId, "COMPLETED", completedAt);
		return addScheduleAssessment(requireOperation(operationId));
	}

	private void processExpiredUnits(LocalDate date) {
		for (Long unitId : repository.unitsToExpire(date)) {
			repository.lockUnit(unitId);
			BloodUnit unit = requireUnit(unitId);
			if (!unit.getExpiresOn().isAfter(date) && !repository.unitHasEvent(unitId, "EXPIRED")) {
				repository.cancelActiveAllocation(unitId);
				repository.setUnitStatus(unitId, "TO_BE_DISCARDED");
				repository.insertEvent(unitId, "EXPIRED", null, "Unit expired on " + unit.getExpiresOn());
			}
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
		int daysFromToday = Math.toIntExact(ChronoUnit.DAYS.between(today, operationDate(operation.getScheduledAt())));
		operation.setDaysFromToday(daysFromToday);
		if ("CANCELLED".equals(operation.getStatus())) {
			operation.setScheduleAssessment("CANCELLED");
		} else if ("COMPLETED".equals(operation.getStatus())) {
			LocalDate completedDate = operationDate(operation.getCompletedAt());
			int comparison = completedDate.compareTo(operationDate(operation.getOriginalScheduledAt()));
			operation.setScheduleAssessment(comparison < 0 ? "EXPEDITED" : comparison > 0 ? "DELAYED" : "ON_TIME");
		} else if (operationDate(operation.getScheduledAt()).isBefore(today)
				|| operation.getScheduledAt().isAfter(operation.getOriginalScheduledAt())) {
			operation.setScheduleAssessment("DELAYED");
		} else if (operation.getScheduledAt().isBefore(operation.getOriginalScheduledAt())) {
			operation.setScheduleAssessment("EXPEDITED");
		} else {
			operation.setScheduleAssessment(daysFromToday == 0 ? "TODAY" : "UPCOMING");
		}
		return operation;
	}

	private LocalDate operationDate(OffsetDateTime scheduledAt) {
		return scheduledAt.withOffsetSameInstant(ZoneOffset.UTC).toLocalDate();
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

	private Donor requireHistoricalDonor(Long id) {
		Donor donor = repository.loadDonorIncludingRetired(id);
		if (donor == null) throw new NotFoundException("donor " + id + " not found");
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

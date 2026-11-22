package ee.taltech.ite4120.bloodbank.repository;

import ee.taltech.ite4120.bloodbank.config.BloodBankConfig;
import java.time.LocalDate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class BloodBankDemoFixture {
	private final JdbcTemplate jdbc;

	public BloodBankDemoFixture(JdbcTemplate jdbc) { this.jdbc = jdbc; }

	public void lockBusinessTables() {
		jdbc.execute("lock table bloodbank.donor, bloodbank.donation, bloodbank.blood_unit, bloodbank.operation, "
				+ "bloodbank.unit_allocation, bloodbank.unit_event, bloodbank.donation_event in share row exclusive mode");
	}

	public boolean isEmpty() {
		return Boolean.TRUE.equals(jdbc.queryForObject("select not exists (select 1 from bloodbank.donor) "
				+ "and not exists (select 1 from bloodbank.donation) and not exists (select 1 from bloodbank.blood_unit) "
				+ "and not exists (select 1 from bloodbank.operation) and not exists (select 1 from bloodbank.unit_allocation) "
				+ "and not exists (select 1 from bloodbank.unit_event) and not exists (select 1 from bloodbank.donation_event)", Boolean.class));
	}

	public void clear() {
		jdbc.update("delete from bloodbank.unit_event");
		jdbc.update("delete from bloodbank.donation_event");
		jdbc.update("delete from bloodbank.unit_allocation");
		jdbc.update("delete from bloodbank.blood_unit");
		jdbc.update("delete from bloodbank.donation");
		jdbc.update("delete from bloodbank.operation");
		jdbc.update("delete from bloodbank.donor");
	}

	public void seed(BloodBankConfig config) {
		LocalDate today = config.simulatedDate();
		int shelfLife = config.shelfLifeDays();
		jdbc.update("insert into bloodbank.donor (donor_code, display_name, blood_type_code) values "
				+ "('D-ELIGIBLE','Eligible donor','O_NEG'),"
				+ "('D-ATTEMPT','Attempt donor','A_POS'),"
				+ "('D-RESERVED','Reserved donor','O_NEG'),"
				+ "('D-EXPIRING','Expiring donor','O_NEG'),"
				+ "('D-AVAILABLE','Available donor','A_POS'),"
				+ "('D-QUARANTINE','Quarantined donor','B_POS'),"
				+ "('D-DISCARDED','Discarded donor','AB_POS'),"
				+ "('D-TRANSFUSED','Transfused donor','B_POS'),"
				+ "('D-RETURN-1','Return donor 1','O_NEG'),"
				+ "('D-RETURN-2','Return donor 2','O_NEG'),"
				+ "('D-RETURN-3','Return donor 3','O_NEG'),"
				+ "('D-REJECTED','Rejected donor','A_POS'),"
				+ "('D-LOW','Low-volume donor','B_POS')");
		String[][] units = {
				{"RESERVED", "O_NEG", Integer.toString(Math.min(10, Math.max(0, shelfLife - 2))), "RESERVED"},
				{"EXPIRING", "O_NEG", Integer.toString(Math.max(0, shelfLife - 2)), "AVAILABLE"},
				{"AVAILABLE", "A_POS", Integer.toString(Math.min(5, Math.max(0, shelfLife - 3))), "AVAILABLE"},
				{"QUARANTINE", "B_POS", Integer.toString(Math.min(1, shelfLife - 1)), "QUARANTINED"},
				{"DISCARDED", "AB_POS", Integer.toString(shelfLife + 5), "DISCARDED"},
				{"TRANSFUSED", "B_POS", Integer.toString(Math.min(20, shelfLife)), "TRANSFUSED"},
				{"RETURN-1", "O_NEG", Integer.toString(Math.min(1, shelfLife - 1)), "RESERVED"},
				{"RETURN-2", "O_NEG", Integer.toString(Math.min(1, shelfLife - 1)), "RESERVED"},
				{"RETURN-3", "O_NEG", Integer.toString(Math.min(1, shelfLife - 1)), "RESERVED"}};
		int index = 0;
		for (String[] row : units) {
			LocalDate donated = today.minusDays(Integer.parseInt(row[2]));
			Long donorId = jdbc.queryForObject("select id from bloodbank.donor where donor_code = ?", Long.class, "D-" + row[0]);
			int volume = config.minimumDonationMl() + Math.min(index++ * 5, config.maximumDonationMl() - config.minimumDonationMl());
			Long donationId = jdbc.queryForObject("insert into bloodbank.donation (donor_id, donated_on, volume_ml, result) values (?, ?, ?, 'ACCEPTED') returning id", Long.class, donorId, donated, volume);
			Long unitId = jdbc.queryForObject("insert into bloodbank.blood_unit (unit_code, donation_id, blood_type_code, status, expires_on) values (?, ?, ?, ?, ?) returning id", Long.class,
					"U-" + row[0], donationId, row[1], row[3], donated.plusDays(shelfLife));
			jdbc.update("insert into bloodbank.unit_event (unit_id, event_type, occurred_at, note) values (?, 'DONATED', ?, 'Fictional donation')", unitId, donated.atTime(8, 0).atOffset(java.time.ZoneOffset.UTC));
			jdbc.update("insert into bloodbank.unit_event (unit_id, event_type, occurred_at, note) values (?, 'QUARANTINED', ?, 'Awaiting testing')", unitId, donated.atTime(9, 0).atOffset(java.time.ZoneOffset.UTC));
			if (!row[3].equals("QUARANTINED") && !row[3].equals("DISCARDED")) {
				jdbc.update("insert into bloodbank.unit_event (unit_id, event_type, occurred_at, note) values (?, 'RESTORED', ?, 'Testing complete')", unitId, donated.atTime(10, 0).atOffset(java.time.ZoneOffset.UTC));
			}
			if (row[3].equals("DISCARDED")) {
				jdbc.update("insert into bloodbank.unit_event (unit_id, event_type, occurred_at, note) values (?, 'EXPIRED', ?, 'Unit expired')", unitId, donated.plusDays(shelfLife).atTime(9, 0).atOffset(java.time.ZoneOffset.UTC));
				jdbc.update("insert into bloodbank.unit_event (unit_id, event_type, occurred_at, note) values (?, 'DISCARDED', ?, 'Fictional disposal')", unitId, today.atTime(9, 0).atOffset(java.time.ZoneOffset.UTC));
			}
		}
		Long rejectedDonor = jdbc.queryForObject("select id from bloodbank.donor where donor_code='D-REJECTED'", Long.class);
		jdbc.update("insert into bloodbank.donation (donor_id, donated_on, volume_ml, result) values (?, ?, ?, 'REJECTED')", rejectedDonor, today.minusDays(1), config.minimumDonationMl());
		Long lowDonor = jdbc.queryForObject("select id from bloodbank.donor where donor_code='D-LOW'", Long.class);
		LocalDate lowDate = today.minusDays(1);
		Long lowDonation = jdbc.queryForObject("insert into bloodbank.donation (donor_id, donated_on, volume_ml, result) values (?, ?, ?, 'LOW_VOLUME') returning id", Long.class, lowDonor, lowDate, Math.max(1, config.minimumDonationMl() - 1));
		Long lowUnit = jdbc.queryForObject("insert into bloodbank.blood_unit (unit_code, donation_id, blood_type_code, status, expires_on) values ('U-LOW', ?, 'B_POS', 'DISCARDED', ?) returning id", Long.class, lowDonation, lowDate.plusDays(shelfLife));
		var lowTime = lowDate.atTime(8, 0).atOffset(java.time.ZoneOffset.UTC);
		jdbc.update("insert into bloodbank.unit_event (unit_id, event_type, occurred_at, note) values (?, 'DONATED', ?, 'Fictional donation')", lowUnit, lowTime);
		jdbc.update("insert into bloodbank.unit_event (unit_id, event_type, occurred_at, note) values (?, 'LOW_VOLUME', ?, 'Collection below the minimum at the time')", lowUnit, lowTime);
		jdbc.update("insert into bloodbank.unit_event (unit_id, event_type, occurred_at, note) values (?, 'DISCARDED', ?, 'Low-volume unit is not allocatable')", lowUnit, lowTime);
		jdbc.update("insert into bloodbank.unit_event (unit_id, event_type, occurred_at, note) values (?, 'COOLDOWN_STARTED', ?, 'Donor cooldown started')", lowUnit, lowTime);
		var plannedTime = today.plusDays(shelfLife == 1 ? 0 : 1).atTime(12, 0).atOffset(java.time.ZoneOffset.UTC);
		var completedTime = today.minusDays(1).atTime(11, 0).atOffset(java.time.ZoneOffset.UTC);
		Long planned = jdbc.queryForObject("insert into bloodbank.operation (operation_code, surgery_room_code, scheduled_at, original_scheduled_at, requested_blood_type_code, required_units, status) values ('OP-PLANNED', 'ROOM-01', ?, ?, 'A_POS', 2, 'PLANNED') returning id", Long.class, plannedTime, plannedTime);
		Long completed = jdbc.queryForObject("insert into bloodbank.operation (operation_code, surgery_room_code, scheduled_at, original_scheduled_at, requested_blood_type_code, required_units, status, completed_at) values ('OP-COMPLETED', 'ROOM-02', ?, ?, 'B_POS', 1, 'COMPLETED', ?) returning id", Long.class, completedTime, completedTime, completedTime);
		Long returning = jdbc.queryForObject("insert into bloodbank.operation (operation_code, surgery_room_code, scheduled_at, original_scheduled_at, requested_blood_type_code, required_units, status) values ('OP-RETURN', 'ROOM-03', ?, ?, 'O_NEG', 3, 'PLANNED') returning id", Long.class, completedTime, completedTime);
		addAllocation("U-RESERVED", planned, "ACTIVE", "RESERVED", today);
		addAllocation("U-TRANSFUSED", completed, "USED", "TRANSFUSED", today.minusDays(1));
		for (int i = 1; i <= 3; i++) addAllocation("U-RETURN-" + i, returning, "ACTIVE", "RESERVED", today);
	}

	private void addAllocation(String code, Long operation, String state, String event, LocalDate date) {
		Long unit = jdbc.queryForObject("select id from bloodbank.blood_unit where unit_code = ?", Long.class, code);
		var time = date.atTime(11, 0).atOffset(java.time.ZoneOffset.UTC);
		jdbc.update("insert into bloodbank.unit_allocation (unit_id, operation_id, allocated_at, state) values (?, ?, ?, ?)", unit, operation, time, state);
		jdbc.update("insert into bloodbank.unit_event (unit_id, event_type, occurred_at, operation_id, note) values (?, ?, ?, ?, 'Demo operation')", unit, event, time, operation);
	}
}

package ee.taltech.ite4120.bloodbank;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class BloodBankDonorLifecycleIT {
	@Container @ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18-alpine");
	@Autowired JdbcTemplate jdbc;
	@Value("${local.server.port}") int port;
	private final ObjectMapper json = new ObjectMapper();

	@Test
	void retirementAndReactivationPreserveHistoryAndCooldown() throws Exception {
		String code = "LIFECYCLE-REACTIVATE";
		HttpResponse<String> created = send("POST", "/api/bloodbank/donors", "{\"donorCode\":\"" + code + "\",\"displayName\":\"Test donor\",\"bloodTypeCode\":\"O_NEG\"}");
		assertThat(created.statusCode()).isEqualTo(201);
		long donor = json.readTree(created.body()).get("id").asLong();
		String donation = "{\"donorId\":" + donor + ",\"donatedOn\":\"" + LocalDate.now() + "\",\"volumeMl\":450,\"result\":\"ACCEPTED\"}";
		HttpResponse<String> saved = send("POST", "/api/bloodbank/donations", donation);
		assertThat(saved.statusCode()).isEqualTo(201);
		long donationId = json.readTree(saved.body()).get("id").asLong();
		long unit = jdbc.queryForObject("select id from bloodbank.blood_unit where donation_id = ?", Long.class, donationId);
		int events = jdbc.queryForObject("select count(*) from bloodbank.unit_event where unit_id = ?", Integer.class, unit);

		assertThat(send("DELETE", "/api/bloodbank/donors/" + donor, "").statusCode()).isEqualTo(204);
		assertThat(send("POST", "/api/bloodbank/donations", donation).statusCode()).isBetween(400, 499);
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.donation where id = ?", Integer.class, donationId)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.unit_event where unit_id = ?", Integer.class, unit)).isEqualTo(events);
		assertThat(send("POST", "/api/bloodbank/donors", "{\"donorCode\":\"" + code + "\",\"displayName\":\"Other\",\"bloodTypeCode\":\"O_NEG\"}").statusCode()).isEqualTo(409);
		assertThat(json.readTree(send("GET", "/api/bloodbank/donors/by-code?code=" + code, "").body()).path("sysStatus").asText()).isEqualTo("C");
		assertThat(send("GET", "/api/bloodbank/donors/" + donor + "/recent-donations", "").statusCode()).isEqualTo(200);
		assertThat(send("PUT", "/api/bloodbank/donations/" + donationId, "{\"donatedOn\":\"" + LocalDate.now() + "\",\"volumeMl\":450,\"result\":\"ACCEPTED\"}").statusCode()).isEqualTo(200);
		HttpResponse<String> reactivated = send("POST", "/api/bloodbank/donors/" + donor + "/reactivate", "{}");
		assertThat(reactivated.statusCode()).isEqualTo(200);
		JsonNode restored = json.readTree(reactivated.body());
		assertThat(restored.get("id").asLong()).isEqualTo(donor);
		assertThat(restored.get("cooldownDaysRemaining").asInt()).isGreaterThan(0);
		assertThat(send("POST", "/api/bloodbank/donations", donation).statusCode()).isEqualTo(409);
	}

	@Test
	void donorListProvidesPaginatedFilteredContract() throws Exception {
		String prefix = "LIFECYCLE-PAGE-";
		for (String suffix : new String[]{"A", "B", "C"}) {
			assertThat(send("POST", "/api/bloodbank/donors", "{\"donorCode\":\"" + prefix + suffix + "\",\"displayName\":\"Test donor\",\"bloodTypeCode\":\"O_NEG\"}").statusCode()).isEqualTo(201);
		}
		HttpResponse<String> response = send("GET", "/api/bloodbank/donors?textContains=" + prefix + "&limit=1&offset=1&sort=donorCode", "");
		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode page = json.readTree(response.body());
		assertThat(page.path("data").size()).isEqualTo(1);
		assertThat(page.path("data").get(0).path("donorCode").asText()).isEqualTo(prefix + "B");
		assertThat(page.path("meta").path("total").asInt()).isEqualTo(3);
		assertThat(send("GET", "/api/bloodbank/donors?sort=unknown", "").statusCode()).isEqualTo(400);
		assertThat(send("GET", "/api/bloodbank/donors?limit=0", "").statusCode()).isEqualTo(400);
	}

	@Test
	void businessListsExposePagingMetadataAndRejectInvalidPaging() throws Exception {
		for (String path : new String[]{"donations", "units", "operations"}) {
			HttpResponse<String> response = send("GET", "/api/bloodbank/" + path + "?limit=1&offset=0", "");
			assertThat(response.statusCode()).isEqualTo(200);
			JsonNode page = json.readTree(response.body());
			assertThat(page.path("data").isArray()).isTrue();
			assertThat(page.path("data").size()).isLessThanOrEqualTo(1);
			assertThat(page.path("meta").path("total").isNumber()).isTrue();
			assertThat(send("GET", "/api/bloodbank/" + path + "?sort=notSupported", "").statusCode()).isEqualTo(400);
			assertThat(send("GET", "/api/bloodbank/" + path + "?offset=-1", "").statusCode()).isEqualTo(400);
		}
	}

	@Test
	void multipleDonorPagesContainAllFilteredRecordsInOrder() throws Exception {
		jdbc.update("insert into bloodbank.donor (donor_code, display_name, blood_type_code) "
				+ "select 'LIFECYCLE-MANY-' || lpad(n::text, 3, '0'), 'Paged donor', 'O_NEG' from generate_series(1, 105) n");
		JsonNode first = json.readTree(send("GET", "/api/bloodbank/donors?textContains=LIFECYCLE-MANY-&limit=100&offset=0&sort=donorCode", "").body());
		JsonNode last = json.readTree(send("GET", "/api/bloodbank/donors?textContains=LIFECYCLE-MANY-&limit=100&offset=100&sort=donorCode", "").body());
		assertThat(first.path("meta").path("total").asInt()).isEqualTo(105);
		assertThat(first.path("data").size()).isEqualTo(100);
		assertThat(last.path("data").size()).isEqualTo(5);
		assertThat(last.path("data").get(4).path("donorCode").asText()).isEqualTo("LIFECYCLE-MANY-105");
		JsonNode reverse = json.readTree(send("GET", "/api/bloodbank/donors?textContains=LIFECYCLE-MANY-&limit=1&sort=-donorCode", "").body());
		assertThat(reverse.path("data").get(0).path("donorCode").asText()).isEqualTo("LIFECYCLE-MANY-105");
	}

	@Test
	void retiredDonorWithVoidedAttemptCanBeReactivated() throws Exception {
		String body = "{\"donorCode\":\"LIFECYCLE-VOID\",\"displayName\":\"Test donor\",\"bloodTypeCode\":\"O_NEG\"}";
		long donor = json.readTree(send("POST", "/api/bloodbank/donors", body).body()).path("id").asLong();
		String donation = "{\"donorId\":" + donor + ",\"donatedOn\":\"" + LocalDate.now() + "\",\"volumeMl\":450,\"result\":\"ACCEPTED\"}";
		long donationId = json.readTree(send("POST", "/api/bloodbank/donations", donation).body()).path("id").asLong();
		assertThat(send("DELETE", "/api/bloodbank/donors/" + donor, "").statusCode()).isEqualTo(204);
		assertThat(send("POST", "/api/bloodbank/donations/" + donationId + "/void", "{}").statusCode()).isEqualTo(204);
		assertThat(send("POST", "/api/bloodbank/donors/" + donor + "/reactivate", "{}").statusCode()).isEqualTo(200);
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.donation_event where donation_id = ? and event_type = 'VOIDED'", Integer.class, donationId)).isEqualTo(1);
		assertThat(send("POST", "/api/bloodbank/donations", donation).statusCode()).isEqualTo(201);
	}

	@Test
	void retirementRacingDonationBlocksAllLaterAttempts() throws Exception {
		String body = "{\"donorCode\":\"LIFECYCLE-RETIRE-RACE\",\"displayName\":\"Test donor\",\"bloodTypeCode\":\"O_NEG\"}";
		long donor = json.readTree(send("POST", "/api/bloodbank/donors", body).body()).path("id").asLong();
		String donation = "{\"donorId\":" + donor + ",\"donatedOn\":\"" + LocalDate.now() + "\",\"volumeMl\":450,\"result\":\"ACCEPTED\"}";
		CountDownLatch start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var retired = executor.submit(() -> { start.await(); return send("DELETE", "/api/bloodbank/donors/" + donor, "").statusCode(); });
			var donated = executor.submit(() -> { start.await(); return send("POST", "/api/bloodbank/donations", donation).statusCode(); });
			start.countDown();
			assertThat(retired.get()).isEqualTo(204);
			assertThat(donated.get()).isIn(201, 404);
		}
		int before = jdbc.queryForObject("select count(*) from bloodbank.donation where donor_id = ?", Integer.class, donor);
		assertThat(send("POST", "/api/bloodbank/donations", donation).statusCode()).isBetween(400, 499);
		assertThat(jdbc.queryForObject("select count(*) from bloodbank.donation where donor_id = ?", Integer.class, donor)).isEqualTo(before);
	}

	@Test
	void ambiguousLegacyCodesAreNotReactivatedOrReused() throws Exception {
		Long retired = jdbc.queryForObject("insert into bloodbank.donor (donor_code, display_name, blood_type_code) values ('LIFECYCLE-AMBIGUOUS', 'Old', 'O_NEG') returning id", Long.class);
		jdbc.update("update bloodbank.donor set sys_status = 'C' where id = ?", retired);
		jdbc.update("insert into bloodbank.donor (donor_code, display_name, blood_type_code) values ('LIFECYCLE-AMBIGUOUS', 'Other', 'O_NEG')");
		assertThat(send("GET", "/api/bloodbank/donors/by-code?code=LIFECYCLE-AMBIGUOUS", "").statusCode()).isEqualTo(409);
		assertThat(send("POST", "/api/bloodbank/donors/" + retired + "/reactivate", "{}").statusCode()).isEqualTo(409);
	}

	@Test
	void simultaneousRegistrationCannotDuplicateCode() throws Exception {
		String body = "{\"donorCode\":\"LIFECYCLE-RACE\",\"displayName\":\"Test donor\",\"bloodTypeCode\":\"O_NEG\"}";
		CountDownLatch start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> { start.await(); return send("POST", "/api/bloodbank/donors", body).statusCode(); });
			var second = executor.submit(() -> { start.await(); return send("POST", "/api/bloodbank/donors", body).statusCode(); });
			start.countDown();
			assertThat(new int[]{first.get(), second.get()}).containsExactlyInAnyOrder(201, 409);
		}
	}

	private HttpResponse<String> send(String method, String path, String body) throws Exception {
		return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
				.header("Authorization", "Bearer tester").header("Content-Type", "application/json")
				.method(method, body.isEmpty() ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
	}
}

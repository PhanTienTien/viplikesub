package com.viplikesub.partner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import com.viplikesub.FakeSmm17;
import com.viplikesub.FakeSmm17.Response;
import com.viplikesub.IntegrationTest;

import tools.jackson.databind.ObjectMapper;

class Smm17ClientTest extends IntegrationTest {

	@Autowired
	Smm17Client client;

	@Autowired
	ObjectMapper mapper;

	@Autowired
	TransactionTemplate tx;

	private static void assertKind(Runnable r, PartnerException.Kind kind) {
		assertThatThrownBy(r::run).isInstanceOfSatisfying(PartnerException.class,
				e -> assertThat(e.getKind()).isEqualTo(kind));
	}

	@Test
	void sendsFormWithKeyAndAction() {
		client.balance();
		var req = FAKE.requests().getFirst();
		assertThat(req).containsEntry("key", FakeSmm17.KEY).containsEntry("action", "balance");
	}

	@Test
	void parsesServicesLeniently() {
		List<Smm17Client.ServiceItem> items = client.services();
		assertThat(items).hasSize(4);
		var like = items.get(0);
		assertThat(like.serviceId()).isEqualTo("1001");
		assertThat(like.rate()).isEqualByComparingTo("35");
		assertThat(like.min()).isEqualTo(100);
		assertThat(like.max()).isEqualTo(100000);
		assertThat(like.refill()).isFalse();
		var follow = items.get(1);
		assertThat(follow.serviceId()).isEqualTo("1002");
		assertThat(follow.rate()).isEqualByComparingTo("120.5");
		assertThat(follow.refill()).isTrue(); // refill = 1
		assertThat(items.get(2).type()).isEqualTo("Custom Comments");
		assertThat(items.get(2).refill()).isFalse(); // refill = "false"
	}

	@Test
	void skipsInvalidRowsButKeepsValidOnes() {
		FAKE.services("""
				[{"service":1,"name":"ok","type":"Default","category":"c","rate":"1","min":"10","max":"100","refill":"true"},
				 {"service":2,"name":"thiếu rate","type":"Default","category":"c","min":"10","max":"100"},
				 {"service":3,"name":"max < min","type":"Default","category":"c","rate":"1","min":"100","max":"10"},
				 {"name":"thiếu mã","type":"Default","category":"c","rate":"1","min":"1","max":"2"},
				 {"service":4,"name":"rate âm","type":"Default","category":"c","rate":"-1","min":"1","max":"2"},
				 {"service":5,"name":"min = 0","type":"Default","category":"c","rate":"1","min":"0","max":"2"},
				 {"service":6,"name":"min = max","type":"Default","category":"c","rate":"0","min":"5","max":"5","refill":0},
				 {"service":7,"name":"min lẻ","type":"Default","category":"c","rate":"1","min":"1.5","max":"9"},
				 "không phải object"]""");
		List<Smm17Client.ServiceItem> items = client.services();
		assertThat(items).extracting(Smm17Client.ServiceItem::serviceId).containsExactly("1", "6");
		assertThat(items.get(0).refill()).isTrue();
		assertThat(items.get(1).refill()).isFalse(); // refill = 0
		assertThat(items.get(1).name()).isEqualTo("min = max");
		assertThat(items.get(1).type()).isEqualTo("Default");
	}

	@Test
	void missingTypeAndCategoryBecomeEmptyStrings() {
		FAKE.services("""
				[{"service":"A1","name":"x","rate":"1","min":"1","max":"2","refill":"yes"}]""");
		Smm17Client.ServiceItem i = client.services().getFirst();
		assertThat(i.type()).isEmpty();
		assertThat(i.category()).isEmpty();
		assertThat(i.refill()).isTrue();
		assertThat(i.serviceId()).isEqualTo("A1");
	}

	@Test
	void largeCatalogIsParsed() {
		FAKE.services(FakeSmm17.bigCatalog(500_000, 5000));
		assertThat(client.services()).hasSize(5000);
	}

	@Test
	void errorShapesAreClassified() {
		FAKE.respond("services", Response.json("{\"error\":\"Service maintenance\"}"));
		assertKind(client::services, PartnerException.Kind.PARTNER_ERROR);

		FAKE.respond("services", new Response(500, "Internal Server Error", 0));
		assertKind(client::services, PartnerException.Kind.HTTP_STATUS);

		FAKE.respond("services", Response.json("<html>not json"));
		assertKind(client::services, PartnerException.Kind.BAD_RESPONSE);

		FAKE.respond("services", Response.json("[]"));
		assertKind(client::services, PartnerException.Kind.EMPTY);

		FAKE.respond("services", Response.json("{\"services\":[]}"));
		assertKind(client::services, PartnerException.Kind.BAD_RESPONSE);

		FAKE.respond("balance", Response.json("{\"currency\":\"VND\"}"));
		assertKind(client::balance, PartnerException.Kind.BAD_RESPONSE);
	}

	@Test
	void balanceAcceptsStringOrNumber() {
		assertThat(client.balance().balance()).isEqualByComparingTo("1500000.50");
		FAKE.respond("balance", Response.json("{\"balance\":98765.4,\"currency\":\"USD\"}"));
		Smm17Client.Balance b = client.balance();
		assertThat(b.balance()).isEqualByComparingTo("98765.4");
		assertThat(b.currency()).isEqualTo("USD");
	}

	@Test
	void slowResponseIsReadTimeout() {
		FAKE.respond("balance", new Response(200, "{\"balance\":\"1\"}", 4000));
		assertKind(client::balance, PartnerException.Kind.READ_TIMEOUT);
	}

	@Test
	void refusedConnectionIsConnectError() {
		Smm17Client c = new Smm17Client(new PartnerProperties(URI.create("http://127.0.0.1:9/api/v2"), true,
				FakeSmm17.KEY, Duration.ofSeconds(2), Duration.ofSeconds(2)), mapper);
		assertKind(c::balance, PartnerException.Kind.CONNECT);
	}

	@Test
	void disabledOrMissingKeyMakesNoNetworkCall() {
		Smm17Client off = new Smm17Client(new PartnerProperties(URI.create(FAKE.url()), false, FakeSmm17.KEY, null,
				null), mapper);
		Smm17Client noKey = new Smm17Client(new PartnerProperties(URI.create(FAKE.url()), true, "  ", null, null),
				mapper);
		assertKind(off::services, PartnerException.Kind.DISABLED);
		assertKind(noKey::balance, PartnerException.Kind.DISABLED);
		assertThat(FAKE.requests()).isEmpty();
	}

	@Test
	void keyIsMaskedInErrors() {
		FAKE.respond("services", new Response(500, "bad key " + FakeSmm17.KEY + " in request", 0));
		assertThatThrownBy(client::services).isInstanceOfSatisfying(PartnerException.class, e -> {
			assertThat(e.getMessage()).doesNotContain(FakeSmm17.KEY).contains(KeyMasker.MASK);
		});
		FAKE.respond("services", Response.json("{\"error\":\"key=" + FakeSmm17.KEY + " invalid\"}"));
		assertThatThrownBy(client::services).hasMessageNotContaining(FakeSmm17.KEY);
	}

	@Test
	void refusesToCallInsideTransaction() {
		assertThatThrownBy(() -> tx.executeWithoutResult(s -> client.balance()))
				.isInstanceOf(IllegalStateException.class);
		assertThat(FAKE.requests()).isEmpty();
	}

	@Test
	void propertiesNeverPrintKey() {
		assertThat(new PartnerProperties(null, true, "abc-secret", null, null).toString()).doesNotContain("abc-secret");
	}
}

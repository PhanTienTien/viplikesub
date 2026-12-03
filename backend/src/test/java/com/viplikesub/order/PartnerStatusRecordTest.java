package com.viplikesub.order;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.viplikesub.OrderIntegrationTest;
import com.viplikesub.partner.PartnerProperties;

/** Trạng thái gốc của đối tác + mốc đồng bộ được lưu, kể cả trạng thái kết thúc / lạ; không lộ key. */
class PartnerStatusRecordTest extends OrderIntegrationTest {

	@Autowired
	PartnerProperties props;

	private Order sync(String partnerStatus, int remains) throws Exception {
		Order o = place(ready("100000"), link(), 1000);
		submitWorker.runOnce();
		assertThat(submission(o).getPartnerStatus()).isNull();
		FAKE.status(submission(o).getPartnerOrderId(), partnerStatus, remains);
		assertThat(syncWorker.runOnce()).isPositive();
		return o;
	}

	private long alerts(String code) {
		return jdbc.queryForObject("select count(*) from alerts where code = ?", Long.class, code);
	}

	@Test
	void terminalStatusesAreRecordedWithSyncTime() throws Exception {
		for (String st : new String[] { "Completed", "Canceled", "Partial" }) {
			Submission s = submission(sync(st, st.equals("Completed") ? 0 : 1000));
			assertThat(s.getPartnerStatus()).isEqualTo(st);
			assertThat(s.getPartnerStatusAt()).isNotNull();
			assertThat(s.getLastSyncedAt()).isNotNull();
			assertThat(s.getSyncFailures()).isZero();
		}
	}

	@Test
	void strangeStatusIsRecordedVerbatimAndAlertsOnReview() throws Exception {
		Order o = sync("Lạ lùng", 5);
		assertThat(submission(o).getPartnerStatus()).isEqualTo("Lạ lùng");
		String code = "order_sync_review";
		String message = "Đơn #" + o.getId() + " %";
		syncWorker.runOnce();
		assertThat(jdbc.queryForObject("select count(*) from alerts where code = ? and message like ?", Long.class, code,
				message)).isZero();
		syncWorker.runOnce();
		assertThat(order(o).getStatus()).isEqualTo(OrderStatus.NEEDS_REVIEW);
		assertThat(jdbc.queryForObject("select count(*) from alerts where code = ? and message like ?", Long.class, code,
				message)).isEqualTo(1);
	}

	@Test
	void statusErrorKeepsLastKnownStatus() throws Exception {
		Order o = sync("In progress", 5);
		FAKE.statusError(submission(o).getPartnerOrderId());
		syncWorker.runOnce();
		assertThat(submission(o).getPartnerStatus()).isEqualTo("In progress");
	}

	@Test
	void wholeBatchFailureAlertsAndKeepsStatus() throws Exception {
		Order o = sync("In progress", 5);
		long before = alerts("order_sync_failed");
		FAKE.respond("status", com.viplikesub.FakeSmm17.Response.json("[]"));
		syncWorker.runOnce();
		assertThat(alerts("order_sync_failed")).isEqualTo(before + 1);
		assertThat(submission(o).getPartnerStatus()).isEqualTo("In progress");
		assertThat(submission(o).getSyncFailures()).isZero();
	}

	@Test
	void longStatusIsCutAndKeyMasked() throws Exception {
		assertThat(submission(sync("y".repeat(101), 5)).getPartnerStatus()).isEqualTo("y".repeat(100));
		assertThat(submission(sync("z".repeat(100), 5)).getPartnerStatus()).isEqualTo("z".repeat(100));
		assertThat(submission(sync("bad " + props.apiKey(), 5)).getPartnerStatus()).isEqualTo("bad ***");
	}
}

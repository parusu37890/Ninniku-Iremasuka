package io.github.parusu37890.ninniku.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 客の来店（詳細設計 3.3・3.6・6.1・6.2・7章、受け入れ条件 1）。 */
class CustomerArrivalTest {

	/** カウントダウンを終えて RUNNING にした営業。 */
	private Game runningGame(ScriptedCustomerSource source) {
		Game game = new Game(TestRules.defaults(), source);
		game.advance(3_000);
		return game;
	}

	private List<Customer> customers(Game game) {
		return game.seats().stream().filter(seat -> !seat.isEmpty()).map(Seat::customer).toList();
	}

	private List<EventType> eventTypes(Game game) {
		return game.eventsSince(0).stream().map(GameEvent::type).toList();
	}

	@Test
	@DisplayName("席は1〜6の6つで、営業を始めた時点では全部空いている")
	void sixEmptySeats() {
		Game game = new Game(TestRules.defaults(), ScriptedCustomerSource.every(20_000));

		assertThat(game.seats()).extracting(Seat::no).containsExactly(1, 2, 3, 4, 5, 6);
		assertThat(game.seats()).allMatch(Seat::isEmpty);
	}

	@Test
	@DisplayName("営業中になった瞬間に、最初の客が座る")
	void firstCustomerArrivesAtZero() {
		Game game = runningGame(ScriptedCustomerSource.every(20_000));

		assertThat(customers(game)).extracting(Customer::id).containsExactly("c1");
		GameEvent arrived = game.eventsSince(0).get(0);
		assertThat(arrived.type()).isEqualTo(EventType.CUSTOMER_ARRIVED);
		assertThat(arrived.gameTimeMs()).isZero();
	}

	@Test
	@DisplayName("次の客は、来店の間隔がたった刻みで座る")
	void nextCustomerArrivesAfterInterval() {
		Game game = runningGame(ScriptedCustomerSource.every(20_000));

		game.advance(19_900);
		assertThat(customers(game)).hasSize(1);

		game.advance(100);
		assertThat(customers(game)).hasSize(2);
	}

	@Test
	@DisplayName("客の ID は、座った順に c1、c2… と振る")
	void customerIdsAreSequential() {
		Game game = runningGame(ScriptedCustomerSource.every(1_000).seats(5, 2, 6));

		game.advance(2_000);

		assertThat(game.seat(5).customer().id()).isEqualTo("c1");
		assertThat(game.seat(2).customer().id()).isEqualTo("c2");
		assertThat(game.seat(6).customer().id()).isEqualTo("c3");
	}

	@Test
	@DisplayName("席を選ぶときは、空いている席の番号を小さい順に渡す")
	void offersEmptySeatsInOrder() {
		ScriptedCustomerSource source = ScriptedCustomerSource.every(1_000).seats(3, 1);
		Game game = runningGame(source);

		game.advance(2_000);

		assertThat(source.offeredSeats).containsExactly(
				List.of(1, 2, 3, 4, 5, 6),
				List.of(1, 2, 4, 5, 6),
				List.of(2, 4, 5, 6));
	}

	@Test
	@DisplayName("座った客の注文は、CustomerSource が決めたもの")
	void customerGetsOrderFromSource() {
		Order order = new Order(Map.of(
				Ingredient.YASAI, Amount.MASHI,
				Ingredient.NINNIKU, Amount.SUKUNAME,
				Ingredient.ABURA, Amount.MASHIMASHI,
				Ingredient.CHEESE, Amount.ARI));
		Game game = runningGame(ScriptedCustomerSource.every(20_000).orders(order));

		assertThat(customers(game).get(0).order()).isEqualTo(order);
	}

	@Test
	@DisplayName("座った客は待っている状態で、期限の残りは期限の長さと同じ")
	void seatedCustomerIsWaiting() {
		Game game = runningGame(ScriptedCustomerSource.every(20_000));

		Customer customer = customers(game).get(0);
		assertThat(customer.state()).isEqualTo(CustomerState.WAITING);
		assertThat(customer.deadlineMs()).isEqualTo(90_000);
		assertThat(customer.deadlineRemainingMs()).isEqualTo(90_000);
	}

	@Test
	@DisplayName("提供期限は、座った時点の基準で決まる")
	void deadlineDependsOnArrivalTime() {
		Game game = runningGame(ScriptedCustomerSource.every(150_000));

		game.advance(150_000);

		Customer second = customers(game).stream().filter(c -> c.id().equals("c2")).findFirst().orElseThrow();
		assertThat(second.deadlineMs()).isEqualTo(67_500);
	}

	@Test
	@DisplayName("来店の間隔は、100ミリ秒単位に切り捨てる")
	void intervalIsFlooredToTick() {
		Game game = runningGame(ScriptedCustomerSource.every(20_000).intervals(20_050));

		game.advance(20_000);

		assertThat(customers(game)).hasSize(2);
	}

	@Test
	@DisplayName("満席なら入店せず、CUSTOMER_TURNED_AWAY を記録する")
	void turnedAwayWhenFull() {
		Game game = runningGame(ScriptedCustomerSource.every(1_000));
		game.advance(5_000);
		assertThat(customers(game)).hasSize(6);

		game.advance(1_000);

		assertThat(customers(game)).hasSize(6);
		assertThat(eventTypes(game)).last().isEqualTo(EventType.CUSTOMER_TURNED_AWAY);
	}

	@Test
	@DisplayName("満席で入店しなかったときも、次の来店の時刻を決める")
	void nextArrivalIsScheduledEvenWhenTurnedAway() {
		Game game = runningGame(ScriptedCustomerSource.every(1_000));
		game.advance(5_000);

		game.advance(2_000);

		assertThat(eventTypes(game)).filteredOn(EventType.CUSTOMER_TURNED_AWAY::equals).hasSize(2);
	}

	@Test
	@DisplayName("再開のカウントダウンが終わっても、最初の客の処理はしない")
	void noExtraCustomerAfterResume() {
		Game game = runningGame(ScriptedCustomerSource.every(20_000));
		game.advance(1_000);
		game.pause(PauseReason.MANUAL);
		game.resume();

		game.advance(3_000);

		assertThat(customers(game)).hasSize(1);
	}

	@Test
	@DisplayName("CUSTOMER_ARRIVED には、客の ID と席の番号が入る")
	void arrivedEventHasCustomerAndSeat() {
		Game game = runningGame(ScriptedCustomerSource.every(20_000).seats(4));

		GameEvent arrived = game.eventsSince(0).get(0);

		assertThat(arrived).isEqualTo(new GameEvent(
				1, 0, EventType.CUSTOMER_ARRIVED, null, "c1", null, null, null, 4, null));
	}

	@Test
	@DisplayName("出来事の番号は1から振り、since より後の出来事だけを返す")
	void eventsSinceReturnsLaterEvents() {
		Game game = runningGame(ScriptedCustomerSource.every(1_000));
		game.advance(2_000);

		assertThat(game.lastEventSeq()).isEqualTo(3);
		assertThat(game.eventsSince(1)).extracting(GameEvent::seq).containsExactly(2L, 3L);
		assertThat(game.eventsSince(3)).isEmpty();
	}

	@Test
	@DisplayName("満席で入店しなかった客は、アウトに数えない")
	void turnedAwayIsNotOut() {
		Game game = runningGame(ScriptedCustomerSource.every(1_000));

		game.advance(6_000);

		assertThat(game.eventsSince(6)).containsExactly(new GameEvent(
				7, 6_000, EventType.CUSTOMER_TURNED_AWAY, null, null, null, null, null, null, null));
		assertThat(game.outs()).isZero();
	}

	@Test
	@DisplayName("来店の間隔は、来店したときのゲーム内の時刻をもとに決める（時間とともに短くなる）")
	void intervalDependsOnCurrentTime() {
		ScriptedCustomerSource source = ScriptedCustomerSource.every(20_000);
		Game game = runningGame(source);

		game.advance(40_000);

		assertThat(source.askedAtMs).containsExactly(0L, 20_000L, 40_000L);
	}
}

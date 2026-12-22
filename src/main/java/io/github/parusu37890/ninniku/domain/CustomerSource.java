package io.github.parusu37890.ninniku.domain;

import java.util.List;

/**
 * 客の来る間隔と注文と座る席を決める（詳細設計 9章、10.2）。
 * 本番は乱数で決める RandomCustomerSource。テストでは決めた順に決めた客を出す。
 */
public interface CustomerSource {

	/**
	 * 次の客が来るまでの間隔。来店のたびに（満席で入店しなかったときも）呼ばれる。
	 * Game が100ミリ秒単位に切り捨てて使う。
	 *
	 * @param gameTimeMs 今のゲーム内の時刻（時間とともに忙しくするのに使う）
	 */
	int nextArrivalIntervalMs(long gameTimeMs);

	/** 座った客の注文。客が座るときだけ呼ばれる。 */
	Order nextOrder();

	/**
	 * 客が座る席を選ぶ。客が座るときだけ呼ばれる。
	 *
	 * @param emptySeatNos 空いている席の番号。番号の小さい順で、1つ以上ある
	 * @return emptySeatNos の中の1つ
	 */
	int chooseSeat(List<Integer> emptySeatNos);
}

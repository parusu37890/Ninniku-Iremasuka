package io.github.parusu37890.ninniku.domain;

/** 具材の量（詳細設計 3.1、4.2）。 */
public enum Amount {
	SUKUNAME,
	FUTSU,
	MASHI,
	MASHIMASHI,
	/** カラメ・トッピングを付ける。 */
	ARI,
	/** 付けない。注文と丼の中身の表には入れない（具材を取り除く指定にだけ使う）。 */
	NASHI
}

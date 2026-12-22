# curl で操作する手順

画面を使わずに、営業を始めて1杯出すまでを curl で動かす手順。受け入れ条件 16（主な操作は curl でも実行して確認できる）の確認に使う。

- URL と送る中身の決まりは詳細設計 4章、エラーの形は 5章にある。
- 手動の時計とシード42で動かすので、いつ試しても同じ結果になる。

## 1. 準備

コマンドは **Git Bash** で動かす。PowerShell では引用符の扱いと変数の書き方が違うので、そのままでは動かない。

1つ目の Git Bash でサーバーを起動する。止めるときは Ctrl+C を押す。

```text
./mvnw spring-boot:run
```

2つ目の Git Bash を開き、毎回書く部分を変数に入れる。

```sh
BASE=http://localhost:8080
JSON="Content-Type: application/json"
```

## 2. 1杯出す

### 2.1 営業を始める

返事の `gameId` を取り出し、これから使う URL の頭を `G` に入れる。

```sh
GAME=$(curl -s -X POST $BASE/api/games -H "$JSON" -d '{"clock":"MANUAL","seed":42}' | sed -E 's/.*"gameId":"([^"]+)".*/\1/')
G=$BASE/api/games/$GAME
echo $G
```

3秒のカウントダウンを終える。返事は長いので、見たい所だけを `grep` で抜き出す。

```sh
curl -s -X POST $G/advance -H "$JSON" -d '{"ms":3000}' | grep -oE '"phase":"[A-Z_]+"|"customer":\{[^}]*\}'
```

`"phase":"RUNNING"` になり、客 `c1` の注文（ヤサイ普通、ニンニクマシ、アブラ少なめ、チーズ、うずら）が見える。

### 2.2 麺をゆでて、丼に入れる

```sh
curl -s -X POST $G/zarus/1/boil | grep -oE '"no":1,"state":"BOILING"'
curl -s -X POST $G/advance -H "$JSON" -d '{"ms":20000}' | grep -oE '"no":1,"state":"READY"'
curl -s -X POST $G/zarus/1/plate -H "$JSON" -d '{"bowl":1,"customerId":"c1"}' | grep -oE '"no":1,"state":"ASSIGNED"[^}]*'
```

客をあとで決めるときは、`customerId` を書かずに麺を入れ、`/bowls/1/assign` に `{"customerId":"c1"}` を送る。

### 2.3 注文どおりに具材を入れる

量は `SUKUNAME`（少なめ）、`FUTSU`（普通）、`MASHI`、`MASHIMASHI`、`ARI`（カラメとトッピング）。`NASHI` を送ると取り除く。

```sh
curl -s -o /dev/null -X PUT $G/bowls/1/ingredients/YASAI   -H "$JSON" -d '{"amount":"FUTSU"}'
curl -s -o /dev/null -X PUT $G/bowls/1/ingredients/NINNIKU -H "$JSON" -d '{"amount":"MASHI"}'
curl -s -o /dev/null -X PUT $G/bowls/1/ingredients/ABURA   -H "$JSON" -d '{"amount":"SUKUNAME"}'
curl -s -o /dev/null -X PUT $G/bowls/1/ingredients/CHEESE  -H "$JSON" -d '{"amount":"ARI"}'
curl -s -X PUT $G/bowls/1/ingredients/UZURA -H "$JSON" -d '{"amount":"ARI"}' | grep -oE '"ingredients":\{"[^}]*\}'
```

### 2.4 提供する

```sh
curl -s -X POST $G/bowls/1/serve -H "$JSON" -d '{"customerId":"c1"}' | grep -oE '"score":-?[0-9]+|"servedCount":[0-9]+'
curl -s "$G?since=0" | grep -oE '"type":"[A-Z_]+"'
```

`"score":100` と `"servedCount":1` が返る。2行目は起きたことの一覧で、最後が `SERVE_CORRECT` になる。

## 3. ほかの操作

```sh
# 止めて、再開する（再開すると3秒のカウントダウンから）
curl -s -X POST $G/pause -H "$JSON" -d '{"reason":"MANUAL"}' | grep -oE '"phase":"[A-Z_]+"'
curl -s -X POST $G/resume | grep -oE '"phase":"[A-Z_]+"'
curl -s -X POST $G/advance -H "$JSON" -d '{"ms":3000}' | grep -oE '"phase":"[A-Z_]+"'

# ざるの麺を捨てる
curl -s -o /dev/null -X POST $G/zarus/2/boil
curl -s -X DELETE $G/zarus/2 | grep -oE '"no":2,"state":"EMPTY","noodleId"'

# 丼を捨てる（空の丼に送っても、何もせず成功する）
curl -s -o /dev/null -w '%{http_code}\n' -X DELETE $G/bowls/1

# 3アウトになるまで一気に進め、結果を見る
curl -s -X POST $G/advance -H "$JSON" -d '{"ms":600000}' | grep -oE '"phase":"[A-Z_]+"|"result":.*'
```

## 4. エラーの返事

`-w '\n%{http_code}\n'` を付けると、ステータスも表示する。

```sh
# 409 NOT_BOILED: ゆで中の麺を丼に入れようとした
G2=$BASE/api/games/$(curl -s -X POST $BASE/api/games -H "$JSON" -d '{"clock":"MANUAL","seed":42}' | sed -E 's/.*"gameId":"([^"]+)".*/\1/')
curl -s -o /dev/null -X POST $G2/advance -H "$JSON" -d '{"ms":3000}'
curl -s -o /dev/null -X POST $G2/zarus/1/boil
curl -s -w '\n%{http_code}\n' -X POST $G2/zarus/1/plate -H "$JSON" -d '{"bowl":1}'

# 409 GAME_OVER: 終わった営業を操作した
curl -s -w '\n%{http_code}\n' -X POST $G/zarus/1/boil

# 404 GAME_NOT_FOUND: 営業がない
curl -s -w '\n%{http_code}\n' $BASE/api/games/00000000-0000-0000-0000-000000000000

# 400 INVALID_REQUEST: 知らない量
curl -s -w '\n%{http_code}\n' -X PUT $G2/bowls/1/ingredients/YASAI -H "$JSON" -d '{"amount":"OMORI"}'
```

営業は、10分使わないとサーバーから消える。続きを送って 404 になったら、2.1 からやり直す。

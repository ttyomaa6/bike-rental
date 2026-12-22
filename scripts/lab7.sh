#!/bin/sh
set -eu
cd "$(dirname "$0")/.."

source_jar=target/bike-rental-1.0-SNAPSHOT.jar
if [ ! -f "$source_jar" ]; then
    echo 'Сначала выполните mvn verify' >&2
    exit 1
fi

runtime=$(mvn -B -q exec:exec -Dexec.executable=echo '-Dexec.args=%classpath')
case "$runtime" in
    */target/classes:*) ;;
    *) echo 'Не удалось определить зависимости JAR' >&2; exit 1 ;;
esac

output=target/lab7
mkdir -p "$output"
jar="$output/bike-rental.jar"
cp "$source_jar" "$jar"
classpath="$jar:${runtime#*:}"
shasum -a 256 "$jar" | tee "$output/before.sha256"
unset APP_CONFIG RENTAL_ADMIN_TOKEN

run_app() {
    name=$1
    shift
    echo "=== $name ==="
    java -cp "$classpath" "$@" Application > "$output/$name.log" 2>&1 || {
        cat "$output/$name.log" >&2
        exit 1
    }
    grep -E 'Конфигурация загружена|Отказ: велосипед .*срок 3|выдан клиенту|Отказ: .*Нет доступных|Администратор досрочно|Досрочное завершение пропущено' "$output/$name.log"
}

expect_error() {
    name=$1
    expected=$2
    shift 2
    if java -cp "$classpath" "$@" Application > "$output/$name.log" 2>&1; then
        echo "Ошибка: $name не был отклонён" >&2
        exit 1
    fi
    grep -F 'Ошибка конфигурации:' "$output/$name.log" | grep -F "$expected"
}

cp config/dev.properties "$output/dev.properties"
run_app dev -Dapp.config="$output/dev.properties" -Dapp.expectedEnvironment=dev
grep -qF 'Отказ: велосипед 10, срок 3 ч.' "$output/dev.log"
grep -qF 'Нет доступных велосипедов' "$output/dev.log"

sed 's/^rental.maxHours=.*/rental.maxHours=4/' config/dev.properties > "$output/dev.properties"
run_app dev-4h -Dapp.config="$output/dev.properties" -Dapp.expectedEnvironment=dev
grep -qF 'Велосипед 10 выдан клиенту Анна на 3 ч.' "$output/dev-4h.log"
shasum -a 256 "$jar" | tee "$output/after.sha256"
cmp "$output/before.sha256" "$output/after.sha256"

(
    APP_CONFIG=config/test.properties
    RENTAL_ADMIN_TOKEN=$(uuidgen)
    export APP_CONFIG RENTAL_ADMIN_TOKEN
    run_app test -Dapp.expectedEnvironment=test
    grep -qF 'Велосипед 12 выдан' "$output/test.log"
    grep -qF 'Администратор досрочно завершил' "$output/test.log"
    awk 'index($0, ENVIRON["RENTAL_ADMIN_TOKEN"]) {exit 1}' "$output/test.log"
)

sed 's/^rental.availableBicycles=.*/rental.availableBicycles=-1/' config/dev.properties > "$output/negative.properties"
sed 's/^rental.maxHours=.*/rental.maxHours=0/' config/dev.properties > "$output/zero.properties"
expect_error negative rental.availableBicycles -Dapp.config="$output/negative.properties"
expect_error zero rental.maxHours -Dapp.config="$output/zero.properties"
expect_error mismatch app.environment -Dapp.config=config/dev.properties -Dapp.expectedEnvironment=test
expect_error no-path 'Укажите файл'
echo "Проверки пройдены. Журналы и контрольные суммы: $output"

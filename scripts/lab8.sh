#!/bin/sh
set -eu
cd "$(dirname "$0")/.."

# Отдельный стенд для защиты. Рабочий каталог Jenkins не затрагивается.
DEPLOY_DIR=$(mktemp -d "${TMPDIR:-/tmp}/bike-rental-lab8.XXXXXX")
export DEPLOY_DIR
echo "Стенд: $DEPLOY_DIR"

for profile in dev test; do
    sh scripts/deploy.sh deploy "$profile"
    sh scripts/deploy.sh verify "$profile"
    cp "$DEPLOY_DIR/smoke.log" "$DEPLOY_DIR/$profile.log"
done

cd "$DEPLOY_DIR"
echo 'Применяем другие лимиты без сборки'
printf 'app.environment=dev\nrental.availableBicycles=3\nrental.maxHours=4\n' > config/dev.properties
java -Dapp.config=config/dev.properties -Dapp.expectedEnvironment=dev -jar application.jar --smoke > changed.log
grep -F 'SMOKE OK environment=dev active=3 maxHours=4' changed.log
cmp application.jar backup/previous-application.jar
cd - > /dev/null

echo 'Обновление с ошибкой и восстановление изменённых настроек'
sh scripts/deploy.sh deploy dev
if sh scripts/deploy.sh verify dev bad-config; then
    echo 'Ошибка: проверка приняла нулевой срок' >&2
    exit 1
fi

cd "$DEPLOY_DIR"
grep -qF 'Ошибка конфигурации: rental.maxHours' smoke.log
grep -qF 'SMOKE OK environment=dev active=3 maxHours=4' rollback.log
cmp application.jar backup/previous-application.jar
cmp config/dev.properties backup/config/dev.properties
cmp config/test.properties backup/config/test.properties
echo "Откат подтверждён. Журналы находятся в $DEPLOY_DIR"

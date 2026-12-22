#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
project=$(pwd -P)
action=${1:-}
profile=${2:-}
artifact="$project/target/bike-rental-1.0-SNAPSHOT.jar"

fail() {
    echo "$*" >&2
    exit 1
}

case "$profile" in dev|test) ;; *) fail 'Ожидается окружение dev или test' ;; esac
case "$action" in deploy|verify) ;; *) fail 'Ожидается команда deploy или verify' ;; esac
case "${DEPLOY_DIR:-}" in /*) ;; *) fail 'Укажите абсолютный DEPLOY_DIR' ;; esac

require_file() {
    [ -f "$1" ] && [ -r "$1" ] && [ -s "$1" ] || fail "Файл отсутствует, пуст или недоступен: $1"
}

copy_checked() {
    require_file "$1"
    cp "$1" "$2"
    cmp "$1" "$2"
}

if [ "$action" = deploy ]; then
    require_file "$artifact"
    require_file config/dev.properties
    require_file config/test.properties
    mkdir -p "$DEPLOY_DIR"
fi
cd "$DEPLOY_DIR"
dir=$(pwd -P)
case "$dir" in /|"$project"|"$project"/*) fail 'Нужен отдельный каталог вне проекта' ;; esac
for path in config backup backup/config .pending application.jar backup/previous-application.jar \
            config/dev.properties config/test.properties backup/config/dev.properties backup/config/test.properties \
            smoke.log rollback.log; do
    [ ! -L "$path" ] || fail "В каталоге развертывания обнаружена символическая ссылка: $path"
done
echo "DEPLOY_DIR=$dir, ENVIRONMENT=$profile"

smoke() {
    require_file application.jar
    require_file "config/$profile.properties"
    java -Dapp.config="config/$profile.properties" -Dapp.expectedEnvironment="$profile" \
        -jar application.jar --smoke > "$1" 2>&1 || { cat "$1" >&2; return 1; }
    cat "$1"
    grep -qF "SMOKE OK environment=$profile " "$1" || fail 'JAR не подтвердил ожидаемый результат'
}

# Метка создаётся только после успешного резервного копирования.
rollback() {
    trap - EXIT
    if [ -f .pending/previous ]; then
        echo 'Rollback: восстанавливаю JAR и оба профиля'
        copy_checked backup/previous-application.jar application.jar
        for env in dev test; do
            copy_checked "backup/config/$env.properties" "config/$env.properties"
        done
        shasum -a 256 application.jar backup/previous-application.jar
        smoke rollback.log
        echo 'Rollback: предыдущая версия проверена'
    elif [ -f .pending/first ]; then
        echo 'Rollback: предыдущей версии нет, удаляю файлы неудачной первой установки'
        rm -f application.jar config/dev.properties config/test.properties
    else
        echo 'Обновление остановлено до замены файлов'
    fi
    rm -f .pending/previous .pending/first .pending/profile
    rmdir .pending
    exit 1
}

if [ "$action" = deploy ]; then
    mkdir -p config backup/config
    mkdir .pending || fail 'Есть незавершённое развертывание. Проверьте .pending и backup'
    trap rollback EXIT
    echo "$profile" > .pending/profile
    if [ -e application.jar ]; then
        copy_checked application.jar backup/previous-application.jar
        for env in dev test; do
            copy_checked "config/$env.properties" "backup/config/$env.properties"
        done
        echo 'Backup: предыдущий JAR и конфигурации сохранены'
        shasum -a 256 backup/previous-application.jar
        touch .pending/previous
    else
        [ ! -e config/dev.properties ] && [ ! -e config/test.properties ] || fail 'Обнаружены настройки без JAR'
        echo 'Первое развертывание'
        touch .pending/first
    fi
    copy_checked "$artifact" application.jar
    for env in dev test; do
        copy_checked "$project/config/$env.properties" "config/$env.properties"
    done
    echo 'SHA-256 собранного и развернутого JAR'
    shasum -a 256 "$artifact" application.jar
    trap - EXIT
    exit 0
fi

[ -f .pending/profile ] || fail 'Нет развернутой версии для проверки'
trap rollback EXIT
[ "$(cat .pending/profile)" = "$profile" ] || fail 'Профиль изменён после Deploy'
if [ "${3:-}" = bad-config ]; then
    echo 'Учебная ошибка: меняю только развернутую копию настроек'
    printf '\nrental.maxHours=0\n' >> "config/$profile.properties"
fi
smoke smoke.log
trap - EXIT
rm -f .pending/previous .pending/first .pending/profile
rmdir .pending
echo 'Развертывание подтверждено'

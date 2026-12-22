pipeline {
    agent any

    options {
        // Checkout выполняется явным этапом ниже
        skipDefaultCheckout()
        disableConcurrentBuilds()
    }

    parameters {
        choice(name: 'ENVIRONMENT', choices: ['dev', 'test'], description: 'Окружение приложения')
        choice(name: 'EXPERIMENT', choices: ['normal', 'test-failure', 'bad-config'],
               description: 'ЛР 8. Обычная сборка, ошибка JUnit или проверка отката')
        booleanParam(
            name: 'RUN_CONDITIONAL',
            defaultValue: false,
            description: 'Выполнить условный этап Conditional'
        )
    }

    environment {
        RENTAL_ENV = "${params.ENVIRONMENT}"
        LAB_EXPERIMENT = "${params.EXPERIMENT}"
        LIVE_DIR = "${env.HOME}/JenkinsDeploy/bike-rental"
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                sh 'git log -1 --oneline'
                script {
                    if (!(params.ENVIRONMENT in ['dev', 'test'])) {
                        error 'Допустимы только окружения dev и test'
                    }
                }
            }
        }

        stage('Build') {
            steps {
                sh 'mvn -B clean compile'
            }
        }

        stage('Static Analysis') {
            steps {
                sh 'mvn checkstyle:check'
            }
            post {
                always {
                    archiveArtifacts artifacts: 'target/checkstyle-result.xml', allowEmptyArchive: true
                }
            }
        }

        stage('Test') {
            steps {
                sh '''
                    if [ "$LAB_EXPERIMENT" = test-failure ]; then
                        # Подменяем только копию dev в target, чтобы JUnit обнаружил чужой профиль.
                        mkdir -p target/profiles
                        cp config/test.properties target/profiles/dev.properties
                        cp config/test.properties target/profiles/test.properties
                        mvn -B test -Dprofiles.dir=target/profiles
                    else
                        mvn -B test
                    fi
                '''
            }
        }

        stage('Conditional') {
            when {
                expression { return params.RUN_CONDITIONAL }
            }
            steps {
                echo 'Условный этап выполняется: RUN_CONDITIONAL = true'
                sh 'mvn -B help:evaluate -Dexpression=project.artifactId -q -DforceStdout'
            }
        }

        stage('Package') {
            steps {
                sh 'mvn package -DskipTests'
            }
        }

        stage('Run with Config') {
            steps {
                withCredentials([string(credentialsId: 'bike-rental-admin-token', variable: 'RENTAL_ADMIN_TOKEN')]) {
                    sh '''
                        set +x
                        test -n "$RENTAL_ADMIN_TOKEN" || { echo 'Не задан токен администратора'; exit 1; }
                        java -Dapp.config="config/$RENTAL_ENV.properties" -Dapp.expectedEnvironment="$RENTAL_ENV" \
                            -jar target/bike-rental-1.0-SNAPSHOT.jar
                    '''
                }
            }
        }

        stage('Deploy') {
            steps {
                script {
                    env.DEPLOY_DIR = env.LIVE_DIR
                    if (params.EXPERIMENT == 'bad-config') {
                        // Проверяем откат на отдельном стенде с предыдущей версией.
                        env.DEPLOY_DIR = sh(returnStdout: true, script: '''
                            mkdir -p "$HOME/JenkinsDeploy"
                            mktemp -d "${LIVE_DIR}-rollback.XXXXXX"
                        ''').trim()
                        sh '''
                            mkdir -p "$DEPLOY_DIR/config"
                            if [ -f "$LIVE_DIR/backup/previous-application.jar" ]; then
                                cp "$LIVE_DIR/backup/previous-application.jar" "$DEPLOY_DIR/application.jar"
                                cp "$LIVE_DIR/backup/config/dev.properties" "$LIVE_DIR/backup/config/test.properties" "$DEPLOY_DIR/config/"
                            elif [ -f "$LIVE_DIR/application.jar" ]; then
                                cp "$LIVE_DIR/application.jar" "$DEPLOY_DIR/application.jar"
                                cp "$LIVE_DIR/config/dev.properties" "$LIVE_DIR/config/test.properties" "$DEPLOY_DIR/config/"
                            fi
                        '''
                    }
                }
                sh 'sh scripts/deploy.sh deploy "$RENTAL_ENV"'
            }
        }

        stage('Run and Verify') {
            steps {
                sh 'sh scripts/deploy.sh verify "$RENTAL_ENV" "$LAB_EXPERIMENT"'
            }
        }

        stage('Lab 8 experiment') {
            when {
                allOf {
                    triggeredBy 'SCMTrigger'
                    expression { params.ENVIRONMENT == 'dev' && params.EXPERIMENT == 'normal' }
                    expression { sh(returnStdout: true, script: 'git log -1 --format=%s').contains('[lab8-check]') }
                }
            }
            steps {
                build job: env.JOB_NAME, wait: false, parameters: [
                    string(name: 'ENVIRONMENT', value: 'test'), string(name: 'EXPERIMENT', value: 'bad-config')
                ]
                build job: env.JOB_NAME, wait: false, parameters: [
                    string(name: 'ENVIRONMENT', value: 'test'), string(name: 'EXPERIMENT', value: 'normal')
                ]
            }
        }
    }
}

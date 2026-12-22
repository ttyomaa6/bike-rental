pipeline {
    agent any

    options {
        // Checkout выполняется явным этапом ниже
        skipDefaultCheckout()
    }

    parameters {
        choice(name: 'ENVIRONMENT', choices: ['dev', 'test'], description: 'Окружение приложения')
        booleanParam(
            name: 'RUN_CONDITIONAL',
            defaultValue: false,
            description: 'Выполнить условный этап Conditional'
        )
    }

    environment {
        RENTAL_ENV = "${params.ENVIRONMENT}"
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                sh 'git log -1 --oneline'
            }
        }

        stage('Build') {
            steps {
                sh 'mvn compile'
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
                sh 'mvn test'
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
                script {
                    if (!(params.ENVIRONMENT in ['dev', 'test'])) {
                        error 'Допустимы только окружения dev и test'
                    }
                }
                withCredentials([string(credentialsId: 'bike-rental-admin-token', variable: 'RENTAL_ADMIN_TOKEN')]) {
                    sh '''
                        set +x
                        test -n "$RENTAL_ADMIN_TOKEN" || { echo 'Не задан токен администратора'; exit 1; }
                        mvn -B exec:java -Dapp.config="config/$RENTAL_ENV.properties" \
                            -Dapp.expectedEnvironment="$RENTAL_ENV"
                    '''
                }
            }
        }
    }
}

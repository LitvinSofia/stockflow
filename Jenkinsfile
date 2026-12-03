pipeline {
    agent any

    tools {
        jdk 'jdk17'
        maven 'maven3'
    }

    options {
        timestamps()
        timeout(time: 60, unit: 'MINUTES')
        disableConcurrentBuilds()
        buildDiscarder(logRotator(numToKeepStr: '20'))
    }

    triggers {
        pollSCM('H/5 * * * *')
    }

    parameters {
        booleanParam(
            name: 'RUN_SONAR',
            defaultValue: true,
            description: 'Запускать анализ SonarQube и ждать Quality Gate'
        )
        booleanParam(
            name: 'RUN_DEPENDENCY_CHECK',
            defaultValue: true,
            description: 'Запускать OWASP Dependency-Check (падает при CVSS >= 7)'
        )
        booleanParam(
            name: 'RUN_PUBLISH',
            defaultValue: true,
            description: 'Публиковать jar и Docker-образ в Nexus'
        )
        booleanParam(
            name: 'RUN_DEPLOY',
            defaultValue: true,
            description: 'Деплоить образ на ВМ 2 и запускать smoke-тест (работает только вместе с RUN_PUBLISH)'
        )
    }

    environment {
        SONAR_PROJECT_KEY = 'stockflow'
        SONAR_MAVEN_PLUGIN = 'org.sonarsource.scanner.maven:sonar-maven-plugin:5.8.0.7211'
        DC_DATA_DIR = '/var/lib/jenkins/dependency-check-data'
        NEXUS_REGISTRY = '192.168.56.10:8082'
        IMAGE_NAME = 'stockflow'
        APP_URL = 'http://192.168.56.11:8080'
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Build & Test') {
            steps {
                // verify = компиляция + unit и интеграционные тесты (Testcontainers) + отчёт и порог JaCoCo
                sh 'mvn -B clean verify'
            }
            post {
                always {
                    junit testResults: 'target/surefire-reports/*.xml', allowEmptyResults: true
                    archiveArtifacts artifacts: 'target/site/jacoco/**', allowEmptyArchive: true
                }
            }
        }

        stage('Dependency-Check') {
            when {
                expression { params.RUN_DEPENDENCY_CHECK }
            }
            steps {
                withCredentials([string(credentialsId: 'nvd-api-key', variable: 'NVD_API_KEY')]) {
                    sh 'mvn -B -Psecurity -DskipTests -Djacoco.skip=true -Ddependency-check.data.dir=${DC_DATA_DIR} verify'
                }
            }
            post {
                always {
                    archiveArtifacts artifacts: 'target/dependency-check-report.*', allowEmptyArchive: true
                }
            }
        }

        stage('SonarQube Analysis') {
            when {
                expression { params.RUN_SONAR }
            }
            steps {
                withSonarQubeEnv('sonarqube') {
                    sh """
                        mvn -B ${SONAR_MAVEN_PLUGIN}:sonar \
                          -Dsonar.projectKey=${SONAR_PROJECT_KEY} \
                          -Dsonar.coverage.jacoco.xmlReportPaths=target/site/jacoco/jacoco.xml
                    """
                }
            }
        }

        stage('Quality Gate') {
            when {
                expression { params.RUN_SONAR }
            }
            steps {
                timeout(time: 10, unit: 'MINUTES') {
                    waitForQualityGate abortPipeline: true
                }
            }
        }

        stage('Publish to Nexus') {
            when {
                expression { params.RUN_PUBLISH }
            }
            steps {
                withCredentials([usernamePassword(
                        credentialsId: 'nexus-credentials',
                        usernameVariable: 'NEXUS_USER',
                        passwordVariable: 'NEXUS_PASSWORD')]) {
                    // тесты и покрытие уже проверены в Build & Test
                    sh 'mvn -B -s ci/settings.xml -DskipTests -Djacoco.skip=true deploy'
                }
            }
        }

        stage('Docker Build & Push') {
            when {
                expression { params.RUN_PUBLISH }
            }
            steps {
                withCredentials([usernamePassword(
                        credentialsId: 'nexus-credentials',
                        usernameVariable: 'NEXUS_USER',
                        passwordVariable: 'NEXUS_PASSWORD')]) {
                    // одинарные кавычки: секреты подставляет shell, а не Groovy
                    sh '''
                        set -e
                        # jar собран в Build & Test и пересобран в deploy; образ только копирует его
                        ls -l target/stockflow-*.jar
                        trap 'docker logout "$NEXUS_REGISTRY"' EXIT
                        echo "$NEXUS_PASSWORD" | docker login "$NEXUS_REGISTRY" -u "$NEXUS_USER" --password-stdin
                        docker build -t "$NEXUS_REGISTRY/$IMAGE_NAME:$BUILD_NUMBER" -t "$NEXUS_REGISTRY/$IMAGE_NAME:latest" .
                        docker push "$NEXUS_REGISTRY/$IMAGE_NAME:$BUILD_NUMBER"
                        docker push "$NEXUS_REGISTRY/$IMAGE_NAME:latest"
                    '''
                }
            }
        }

        stage('Deploy to VM 2') {
            when {
                // образ с тегом $BUILD_NUMBER появляется только после публикации
                expression { params.RUN_DEPLOY && params.RUN_PUBLISH }
            }
            steps {
                withCredentials([string(credentialsId: 'ansible-vault-pass', variable: 'VAULT_PASS')]) {
                    // ansible.cfg лежит в ansible/, поэтому запускаем оттуда
                    dir('ansible') {
                        sh '''
                            set -e
                            VAULT_FILE="$(mktemp)"
                            trap 'rm -f "$VAULT_FILE"' EXIT
                            printf '%s' "$VAULT_PASS" > "$VAULT_FILE"
                            ansible-playbook playbooks/deploy.yml \
                                --vault-password-file "$VAULT_FILE" \
                                -e stockflow_image_tag="nonexistent-tag-999"
                        '''
                    }
                }
            }
        }

        stage('Smoke Test') {
            when {
                expression { params.RUN_DEPLOY && params.RUN_PUBLISH }
            }
            steps {
                sh 'BASE_URL="$APP_URL" bash scripts/smoke-test.sh'
            }
        }
    }

    post {
        success {
            echo 'Pipeline finished successfully'
        }
        failure {
            echo 'Pipeline failed: see the stage logs above'
        }
    }
}
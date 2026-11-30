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
    }

    environment {
        SONAR_PROJECT_KEY = 'stockflow'
        SONAR_MAVEN_PLUGIN = 'org.sonarsource.scanner.maven:sonar-maven-plugin:5.1.0.4751'
        DC_DATA_DIR = '/var/lib/jenkins/dependency-check-data'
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
                    // Тесты и JaCoCo уже отработали в предыдущей стадии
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
FROM eclipse-temurin:21-jre
WORKDIR /work
COPY target/quarkus-app/lib/ /work/lib/
COPY target/quarkus-app/*.jar /work/
COPY target/quarkus-app/app/ /work/app/
COPY target/quarkus-app/quarkus/ /work/quarkus/
EXPOSE 8080
USER 1001
ENV JAVA_OPTS_APPEND="-XX:MaxRAMPercentage=70"
ENTRYPOINT ["java","-XX:MaxRAMPercentage=70","-jar","/work/quarkus-run.jar"]

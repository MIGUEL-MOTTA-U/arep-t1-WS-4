# Microframework Workshop - Dependency Injection & HTTP Server

### [Miguel Angel Motta Urrea](https://github.com/MIGUEL-MOTTA-U)
### 25/01/2025

## Contents
- [Objective](#objective)
- [Requirements](#requirements)
- [Setup](#setup)
- [Running the Framework](#running-the-framework)
- [Testing the Framework](#testing-the-framework)
- [Automated Tests](#automated-tests)
- [Deployment AWS](#deployment-aws)
- [Conclusión y Video](#conclusion)

## Objective
Este proyecto extiende un servidor web existente transformándolo en un microframework completo con inyección de dependencias e integración de servicios REST. El framework permite a los desarrolladores crear aplicaciones web usando anotaciones para definir controladores, componentes e inyección de dependencias, similar a frameworks como Spring Boot pero en una implementación más ligera.
Adicionalmente, el framework soporta gestión de peticiones concurrentes y contenerización con Docker.

### Funcionalidades principales:
1) **Inyección de Dependencias**: Sistema completo de IoC (Inversion of Control) con anotaciones `@Component` y `@Autowired`
2) **Controladores REST**: Definición de servicios REST usando `@RestController` y `@GetMapping`
3) **Parámetros de consulta**: Manejo automático de parámetros usando `@RequestParam`
4) **Archivos estáticos**: Servicio de archivos estáticos configurable
5) **Validación de rutas**: Sistema robusto de validación de paths
6) **Patrón Singleton**: Gestión centralizada de la aplicación
7) **Manejo de concurrencia**: Soporte para múltiples conexiones simultáneas
8) **Contenerización con Docker**: Dockerfile para desplegar el framework en contenedores

## Requirements

* Java 17 o superior
* Maven 3.6.0 o superior
* Git
* Un editor de texto o IDE (e.g., NetBeans, IntelliJ IDEA, VSCode)
* Docker (opcional, para contenerización)

## Setup
1. Clona el repositorio en tu máquina local:
```shell
git clone https://github.com/MIGUEL-MOTTA-U/arep-t1-WS-3.git
```
1. Navega al directorio del proyecto:
```shell
cd arep-t1-WS-3
```
2. Construye el proyecto usando Maven:
```shell
mvn clean install
```

## Running the Framework
Comando para ejecutar el servidor desde consola:
```shell
java -jar target/arep-t1-WS-3-1.0-SNAPSHOT.jar
```
![Server Running](ws-screenshots/img.png)

La respuesta del servidor al acceder a `http://localhost:8080/api/v1/users/greeting?name` (porque no se 
envía el parámetro de name, el default es "World"):

![Greeting Response](ws-screenshots/img_1.png)

### Apagado elegante del servidor
Para apagar el servidor de forma elegante por medio de un Hook de RunTime se configuró para usar el método
`stopServer()` en la clase `HTTPServerImpl`, que se llama automáticamente cuando la JVM recibe una señal
de terminación (como `CTRL+C` en la consola). Aquí está el fragmento relevante del código para apagar el
servidor de manera elegante:
```java
public static void start(int port) {
        if (executor.isShutdown()) executor = Executors.newCachedThreadPool();
        // Add shutdown hook to stop the server gracefully
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            logger.info("Shutdown hook triggered - stopping server gracefully...");
            stopServer();
        }));
        ServerSocket serverSocket = null;
        running.set(true);
        // start server ...
        // Handle requests ...
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
```

## Containerization with Docker
Para construir y correr el contenedor Docker:
1. Construye la imagen Docker:

```shell
  docker build -t microframework-workshop-img .
```
![Docker Build](ws-screenshots/img_6.png)

2. Corre el contenedor:
```shell
  docker run --rm -p 8080:8080 microframework-workshop-img
```
![Docker Run](ws-screenshots/img_7.png)


### Testing the Framework

Accede al servidor en [`http://localhost:8080/api/v1/users/greeting?name=YourName`](http://localhost:8080/api/v1/users/greeting?name=YourName)

![Docker Greeting](ws-screenshots/img_8.png)

![Docker Greeting 2](ws-screenshots/img_9.png)

Para terminar el contenedor, usa `CTRL+C` en la terminal donde se está ejecutando
(si se prefiere correr el contenedor en segundo plano, usa `-d` en el comando `docker run` y luego `docker stop <container_id>` para detenerlo).

### Automated Tests


Para correr las pruebas automatizadas, usa el siguiente comando Maven:
```shell
mvn test
```
Se agregó un test unitario para verificar el funcionamiento del servicio concurrente (para más información de CountDownLatch como mecanismo de sincronización, ver [aquí](https://docs.oracle.com/javase/7/docs/api/java/util/concurrent/CountDownLatch.html)):
```java
@Test
    void server_handlesConcurrentRequests() throws Exception {
        // Primero configuramos el servidor para que tenga un endpoint que simule una operación lenta 
        HTTPServerImpl.get("/slow", (request, response) -> {
            try {
                Thread.sleep(1000); // Simular trabajo de 1 segundo durante esta request
                response.setBody("Slow response completed");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return response;
        });
        // Iniciamos el servidor en un hilo separado al hilo principal de la prueba
        Thread serverThread = new Thread(() -> HTTPServerImpl.start(8080));
        serverThread.start();
        Thread.sleep(500);

        try {
            // Ahora hacemos múltiples peticiones concurrentes al endpoint /slow
            int numClients = 3;
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch completionLatch = new CountDownLatch(numClients);
            List<Long> responseTimes = new ArrayList<>();

            for (int i = 0; i < numClients; i++) {
                new Thread(() -> {
                    // Hacer petición HTTP
                    // ...
                }).start();
            }
            // Iniciar todas las peticiones al mismo tiempo, usamos countdown latch para sincronización 
            long totalStartTime = System.currentTimeMillis();
            startLatch.countDown();

            // Esperar a que todas las peticiones se completen
            assertTrue(completionLatch.await(5, TimeUnit.SECONDS),
                    "Todas las peticiones deberían completarse en 5 segundos");

            long totalTime = System.currentTimeMillis() - totalStartTime;
            // Verificar que el tiempo total sea cercano a 1 segundo, no a 3 segundos
            assertTrue(totalTime < 2000,
                    "El tiempo total debería ser menor a 2 segundos para 3 peticiones concurrentes de 1 segundo cada una. Tiempo real: " + totalTime + "ms");
            // Verificar que todas las peticiones hayan sido completadas
            assertEquals(numClients, responseTimes.size(),
                    "Deberían haberse completado todas las peticiones");

        } finally {
            HTTPServerImpl.stop();
            Thread.sleep(200); // Time to close thread pool
            serverThread.interrupt();
        }
    }
```

![ Test Results](ws-screenshots/img_10.png)

## Deployment AWS
Para desplegar la aplicación en AWS, se puede usar un servicio como Elastic Beanstalk o
EC2.

Aquí se muestran las pruebas del despliegue en una instancia EC2:
1. Primero se hizo pull de la imagen Docker al servidor EC2:
```shell
docker pull miguelmotta/server-app
```
![img.png](ws-screenshots/img_12.png)

2. Luego se corrió el contenedor en la instancia EC2:
```shell
docker run --rm -p 8080:8080 --name Server1 miguelmotta/server-app:latest
```
![img_1.png](ws-screenshots/img_13.png)

3. Finalmente, se accedió al servidor desde el navegador usando la IP pública de la instancia EC2 (para esto se debe tener el puerto 8080 abierto en el grupo de seguridad):

![img_2.png](ws-screenshots/img_14.png)

![img_3.png](ws-screenshots/img_15.png)


![img_4.png](ws-screenshots/img_16.png)

Al estar conectados en la máquina EC2, se pueden ver los logs del contenedor Docker:
![img_5.png](ws-screenshots/img_17.png)

### Conclusion
Este proyecto demuestra cómo construir un microframework web ligero en Java con inyección de dependencias, manejo de rutas REST y soporte para concurrencia. 
La integración con Docker facilita el despliegue en cualquier entorno, incluyendo servicios en la nube como AWS. El framework es extensible y puede servir como base para aplicaciones web más complejas.
Aún hay muchas mejoras posibles, como soporte para más métodos HTTP, middleware, y una gestión de errores más robusta. Sin embargo, este proyecto proporciona una base sólida para entender los conceptos clave detrás de los microframeworks web modernos.

El video de la demostración del proyecto está disponible en el siguiente enlace:
[Video Demonstration](https://youtu.be/CQyrpJaDxwE)
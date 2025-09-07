package escuelaing.edu.co.framework.services.implementations;

import escuelaing.edu.co.framework.models.HTTPFrameworkRequest;
import escuelaing.edu.co.framework.models.HTTPFrameworkResponse;
import escuelaing.edu.co.framework.services.interfaces.HTTPServerHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class HTTPServerImplSimpleTest {

    private Path tmpResources;

    @Mock
    private HTTPServerHandler mockHandler;

    @BeforeEach
    void setUp() throws Exception {
        tmpResources = Files.createTempDirectory("httpserver_test_" + UUID.randomUUID());
        Field resPathField = HTTPServerImpl.class.getDeclaredField("RESOURCES_PATH");
        resPathField.setAccessible(true);
        resPathField.set(null, tmpResources.toAbsolutePath().toString());
    }

    @AfterEach
    void tearDown() throws Exception {
        if (tmpResources != null && Files.exists(tmpResources)) {
            Files.walk(tmpResources)
                    .map(Path::toFile)
                    .sorted((a, b) -> -a.compareTo(b))
                    .forEach(File::delete);
        }
    }

    @Test
    void get_registersRoute() throws Exception {
        HTTPServerImpl.get("/miRuta", mockHandler);
        Field routesField = HTTPServerImpl.class.getDeclaredField("routes");
        routesField.setAccessible(true);
        Map<String, HTTPServerHandler> routes = (Map<String, HTTPServerHandler>) routesField.get(null);
        assertTrue(routes.containsKey("/miRuta"), "La ruta registrada debe estar presente.");
        assertSame(mockHandler, routes.get("/miRuta"), "El handler almacenado debe ser el mismo objeto pasado.");
    }

    @Test
    void staticFiles_createsDirectoryAndUpdatesPath() throws Exception {
        String newDir = "/static_test_dir";
        HTTPServerImpl.staticFiles(newDir);
        Field resPathField = HTTPServerImpl.class.getDeclaredField("RESOURCES_PATH");
        resPathField.setAccessible(true);
        String newResPath = (String) resPathField.get(null);
        File dir = new File(newResPath);
        assertTrue(dir.exists() && dir.isDirectory(), "El directorio pasado a staticFiles debe haberse creado.");
        assertTrue(newResPath.endsWith(newDir), "RESOURCES_PATH debe actualizarse con el sufijo indicado.");
    }

    @Test
    void post_put_delete_doNotRegisterRoutes_inCurrentImpl() throws Exception {
        HTTPServerImpl.post("/p", mockHandler);
        HTTPServerImpl.put("/u", mockHandler);
        HTTPServerImpl.delete("/d", mockHandler);
        Field routesField = HTTPServerImpl.class.getDeclaredField("routes");
        routesField.setAccessible(true);
        Map<String, HTTPServerHandler> routes = (Map<String, HTTPServerHandler>) routesField.get(null);
        assertFalse(routes.containsKey("/p"), "POST no debería registrar rutas en la implementación actual.");
        assertFalse(routes.containsKey("/u"), "PUT no debería registrar rutas en la implementación actual.");
        assertFalse(routes.containsKey("/d"), "DELETE no debería registrar rutas en la implementación actual.");
    }

    @Test
    void stop_setsRunningFalse() throws Exception {
        Field runningField = HTTPServerImpl.class.getDeclaredField("running");
        runningField.setAccessible(true);
        runningField.set(null, new AtomicBoolean(true));
        HTTPServerImpl.stop();
        AtomicBoolean runningAfter = (AtomicBoolean) runningField.get(null);
        assertFalse(runningAfter.get(), "Después de stop(), el flag running debe ser false.");
    }

    @Test
    void get_handlesQueryParameters() throws Exception {
        HTTPServerImpl.get("/hello", (request, response) -> {
            response.setBody("Hello " + request.getValue("name"));
            return response;
        });
        Field routesField = HTTPServerImpl.class.getDeclaredField("routes");
        routesField.setAccessible(true);
        Map<String, HTTPServerHandler> routes = (Map<String, HTTPServerHandler>) routesField.get(null);
        assertTrue(routes.containsKey("/hello"), "La ruta /hello debe estar registrada.");
        HTTPFrameworkRequest mockRequest = new HTTPFrameworkRequest("/hello?name=Miguel");
        HTTPFrameworkResponse mockResponse = new HTTPFrameworkResponse();
        HTTPFrameworkResponse result = routes.get("/hello").handleRequest(mockRequest, mockResponse);
        assertTrue(result.getBody().contains("Hello Miguel"),
                "La respuesta debe contener el nombre extraído del parámetro de consulta.");
    }

    @Test
    void server_handlesConcurrentRequests() throws Exception {
        HTTPServerImpl.get("/slow", (request, response) -> {
            try {
                Thread.sleep(1000); // Simular trabajo de 1 segundo
                response.setBody("Slow response completed");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return response;
        });

        Thread serverThread = new Thread(() -> HTTPServerImpl.start(8080));
        serverThread.start();
        Thread.sleep(500);

        try {
            int numClients = 3;
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch completionLatch = new CountDownLatch(numClients);
            List<Long> responseTimes = new ArrayList<>();

            for (int i = 0; i < numClients; i++) {
                new Thread(() -> {
                    try {
                        startLatch.await();
                        long startTime = System.currentTimeMillis();

                        // Hacer petición HTTP
                        Socket socket = new Socket("localhost", 8080);
                        PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
                        BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));

                        out.println("GET /slow HTTP/1.1");
                        out.println("Host: localhost");
                        out.println();

                        String response;
                        while ((response = in.readLine()) != null) {
                            if (response.isEmpty()) break;
                        }

                        long endTime = System.currentTimeMillis();
                        synchronized (responseTimes) {
                            responseTimes.add(endTime - startTime);
                        }

                        socket.close();
                    } catch (Exception e) {
                        fail("Error en petición concurrente: " + e.getMessage());
                    } finally {
                        completionLatch.countDown();
                    }
                }).start();
            }

            long totalStartTime = System.currentTimeMillis();
            startLatch.countDown();

            assertTrue(completionLatch.await(5, TimeUnit.SECONDS),
                    "Todas las peticiones deberían completarse en 5 segundos");

            long totalTime = System.currentTimeMillis() - totalStartTime;
            assertTrue(totalTime < 2000,
                    "El tiempo total debería ser menor a 2 segundos para 3 peticiones concurrentes de 1 segundo cada una. Tiempo real: " + totalTime + "ms");
            assertEquals(numClients, responseTimes.size(),
                    "Deberían haberse completado todas las peticiones");

        } finally {
            HTTPServerImpl.stop();
            Thread.sleep(200); // Time to close thread pool
            serverThread.interrupt();
        }
    }
}
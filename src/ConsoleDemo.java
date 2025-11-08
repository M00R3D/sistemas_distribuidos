import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

/**
 * Punto de entrada que delega la interacción con el usuario al menú.
 */
public class ConsoleDemo {
    public static void main(String[] args) {
        new ConsoleMenu().start();
    }
}

/**
 * Clase responsable exclusivamente de la interacción con el usuario:
 * - muestra el menú
 * - recibe entradas
 * - invoca las demos correspondientes en DemoRunner
 *
 * Separar el menú permite que la lógica de las demos quede limpia y fácil
 * de leer para estudiantes.
 */
class ConsoleMenu {
    private final Scanner scanner = new Scanner(System.in);

    void start() {
        while (true) {
            printMenu();
            String option = scanner.nextLine().trim();
            if ("0".equals(option)) {
                System.out.println("Saliendo...");
                scanner.close();
                return;
            }
            handleOption(option);
            System.out.println("\nPresiona Enter para continuar...");
            scanner.nextLine();
        }
    }

    private void printMenu() {
        System.out.println("\n=== DEMO: sincrónico / asincrónico / rendez-vous / remoto ===");
        System.out.println("1) Proceso SINCRÓNICO (secuencial)");
        System.out.println("2) Proceso ASINCRÓNICO (CompletableFuture)");
        System.out.println("3) Rendez-vous SIMPLE (CountDownLatch)");
        System.out.println("4) Rendez-vous EXTENDIDO / Invocación remota (HTTP local)");
        System.out.println("5) Encadenamiento CompletableFuture (chain)");
        System.out.println("0) Salir");
        System.out.print("Elige una opción: ");
    }

    private void handleOption(String opt) {
        switch (opt) {
            case "1": DemoRunner.runSynchronousDemo(); break;
            case "2": DemoRunner.runAsynchronousDemo(); break;
            case "3": DemoRunner.runRendezvousSimpleDemo(); break;
            case "4": DemoRunner.runRendezvousExtendedRemoteDemo(); break;
            case "5": DemoRunner.runCompletableFutureChainDemo(); break;
            default: System.out.println("Opción inválida.");
        }
    }
}

/**
 * Contiene las implementaciones de las demos.
 * Cada método está documentado para que los estudiantes comprendan
 * el objetivo y el mecanismo básico usado.
 */
class DemoRunner {

    /**
     * 1) Demostración sincrónica:
     * Ejecuta tres tareas de forma secuencial, cada una bloquea hasta finalizar.
     * Útil para comparar con la versión asíncrona donde las tareas se ejecutan en paralelo.
     */
    static void runSynchronousDemo() {
        System.out.println("\n== PROCESO SINCRÓNICO ==");
        System.out.println("Ejecutando 3 tareas en secuencia (cada una bloquea hasta terminar).");
        try {
            simulateWorkWithDelay("Tarea A (albañiles)", 1000);
            simulateWorkWithDelay("Tarea B (carpinteros)", 1200);
            simulateWorkWithDelay("Tarea C (fontaneros)", 800);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.out.println("Proceso sincrónico interrumpido.");
        }
    }

    /**
     * Método auxiliar que simula trabajo con retardo.
     *
     * @param name nombre descriptivo de la tarea
     * @param millis tiempo que tarda la tarea (simulado) en milisegundos
     * @throws InterruptedException si el hilo es interrumpido
     */
    static void simulateWorkWithDelay(String name, long millis) throws InterruptedException {
        System.out.println("Iniciando: " + name);
        Thread.sleep(millis);
        System.out.println("Terminado:  " + name);
    }

    /**
     * 2) Demostración asíncrona:
     * Lanza tres tareas en paralelo mediante CompletableFuture.supplyAsync y un ExecutorService.
     * Muestra cómo manejar excepciones en uno de los futuros y cómo combinar resultados con allOf.
     */
    static void runAsynchronousDemo() {
        System.out.println("\n== PROCESO ASINCRÓNICO ==");
        System.out.println("Lanzando 3 tareas en paralelo con CompletableFuture + ExecutorService.");

        ExecutorService executor = Executors.newFixedThreadPool(3);
        try {
            CompletableFuture<String> f1 = CompletableFuture.supplyAsync(() -> fastSimulatedTask("Worker-1", 1400), executor);
            CompletableFuture<String> f2 = CompletableFuture.supplyAsync(() -> fastSimulatedTask("Worker-2", 900), executor);

            // Se especifica el tipo genérico para que exceptionally mantenga CompletableFuture<String>
            CompletableFuture<String> f3 = CompletableFuture.<String>supplyAsync(() -> {
                fastSimulatedTask("Worker-3 (error)", 700);
                throw new RuntimeException("Error intencional en Worker-3");
            }, executor).exceptionally(ex -> "Worker-3 fallo: " + ex.getMessage());

            CompletableFuture<Void> all = CompletableFuture.allOf(f1, f2, f3);
            all.thenRun(() -> {
                try {
                    System.out.println("\nResultados:");
                    System.out.println(" - " + f1.get());
                    System.out.println(" - " + f2.get());
                    System.out.println(" - " + f3.get());
                } catch (Exception e) {
                    System.out.println("Error obteniendo resultados: " + e.getMessage());
                }
            }).join();
        } finally {
            executor.shutdownNow();
        }
    }

    /**
     * Simula una tarea breve que devuelve una cadena indicando el resultado.
     *
     * @param name nombre de la tarea
     * @param millis tiempo de trabajo simulado
     * @return resultado textual de la tarea
     */
    static String fastSimulatedTask(String name, long millis) {
        try {
            System.out.println(name + " iniciando...");
            Thread.sleep(millis);
            System.out.println(name + " terminado.");
            return name + " -> OK";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return name + " -> Interrumpido";
        }
    }

    /**
     * 3) Rendez-vous simple:
     * Usa CountDownLatch para esperar a que N "obreros" lleguen a un punto común.
     * Cada obrero hace trabajo variable, luego llama countDown; el hilo principal espera await().
     */
    static void runRendezvousSimpleDemo() {
        System.out.println("\n== RENDEZ-VOUS SIMPLE ==");
        final int workers = 4;
        CountDownLatch readyLatch = new CountDownLatch(workers);
        ExecutorService pool = Executors.newFixedThreadPool(workers);

        for (int i = 1; i <= workers; i++) {
            final int id = i;
            pool.submit(() -> {
                try {
                    long workTime = 500 + (long) (Math.random() * 1500);
                    System.out.printf("Obrero-%d: trabajando (%.0f ms)...%n", id, (double) workTime);
                    Thread.sleep(workTime);
                    System.out.printf("Obrero-%d: llega al rendez-vous.%n", id);
                    readyLatch.countDown();
                    Thread.sleep(300);
                    System.out.printf("Obrero-%d: continúa tarea posterior.%n", id);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }

        System.out.println("Esperando a que todos los obreros lleguen al rendez-vous...");
        try {
            readyLatch.await();
            System.out.println("¡Todos han llegado! procedemos a la siguiente fase.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.out.println("Espera interrumpida.");
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * 4) Rendez-vous extendido / Invocación remota:
     * - Arranca un servidor HTTP local que simula un servicio remoto.
     * - Hace llamadas asíncronas con HttpClient y combina resultados con CompletableFuture.allOf.
     *
     * Nota: requiere JDK 11+ por HttpClient.
     */
    static void runRendezvousExtendedRemoteDemo() {
        System.out.println("\n== RENDEZ-VOUS EXTENDIDO / INVOCACIÓN REMOTA ==");
        final int port = 8000;
        ExecutorService serverExecutor = Executors.newSingleThreadExecutor();
        HttpServer server = null;

        try {
            server = HttpServer.create(new InetSocketAddress(port), 0);
            server.createContext("/remote-task", new SimulatedRemoteHandler());
            server.setExecutor(Executors.newCachedThreadPool());

            HttpServer serverRef = server;
            serverExecutor.submit(() -> {
                serverRef.start();
                System.out.println("Servidor remoto simulado iniciado en http://localhost:" + port + "/remote-task");
            });

            Thread.sleep(300); // dejar tiempo al servidor para arrancar

            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
            HttpRequest request = HttpRequest.newBuilder()
                    .GET()
                    .uri(URI.create("http://localhost:" + port + "/remote-task"))
                    .timeout(Duration.ofSeconds(10))
                    .build();

            System.out.println("\nEnviando petición remota asíncrona...");
            client.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(resp -> {
                    System.out.println("Respuesta recibida: status=" + resp.statusCode());
                    return resp.body();
                })
                .thenAccept(body -> System.out.println("Cuerpo de la respuesta: " + body))
                .exceptionally(ex -> {
                    System.out.println("Falló la invocación remota: " + ex.getMessage());
                    return null;
                }).join();

            System.out.println("\nInvocando 3 servicios remotos en paralelo y esperando todos (rendezvous extendido).");
            List<CompletableFuture<String>> futures = new ArrayList<>();
            for (int i = 1; i <= 3; i++) {
                final int jobId = i;
                HttpRequest r = HttpRequest.newBuilder()
                        .GET()
                        .uri(URI.create("http://localhost:" + port + "/remote-task?job=" + jobId))
                        .build();
                CompletableFuture<String> f = client.sendAsync(r, HttpResponse.BodyHandlers.ofString())
                        .thenApply(HttpResponse::body)
                        .exceptionally(ex -> "Error en job " + jobId + ": " + ex.getMessage());
                futures.add(f);
            }

            CompletableFuture<Void> all = CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]));
            all.thenRun(() -> {
                System.out.println("Todas las invocaciones remotas han terminado. Resultados:");
                for (int i = 0; i < futures.size(); i++) {
                    try {
                        System.out.println(" - job " + (i + 1) + ": " + futures.get(i).get());
                    } catch (Exception e) {
                        System.out.println(" - job " + (i + 1) + ": error obteniendo resultado");
                    }
                }
            }).join();

        } catch (IOException | InterruptedException e) {
            System.out.println("Error en demo remota: " + e.getMessage());
            Thread.currentThread().interrupt();
        } finally {
            if (server != null) server.stop(0);
            serverExecutor.shutdownNow();
        }
    }

    /**
     * Handler que simula trabajo en un servicio remoto:
     * - lee parámetro opcional job=n
     * - duerme un tiempo aleatorio
     * - responde con texto
     */
    static class SimulatedRemoteHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String query = exchange.getRequestURI().getQuery();
            int delay = 500 + (int) (Math.random() * 1200);
            String job = (query != null && query.contains("job=")) ? query.split("job=")[1] : "single";
            String reply = "Resultado remoto (job=" + job + ") tras " + delay + "ms";

            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            exchange.getResponseHeaders().add("Content-Type", "text/plain; charset=utf-8");
            byte[] bytes = reply.getBytes();
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }
    }

    /**
     * 5) Ejemplo de encadenamiento con CompletableFuture:
     * Demuestra thenApply, thenCompose y exceptionally.
     */
    static void runCompletableFutureChainDemo() {
        System.out.println("\n== ENCADENAMIENTO CompletableFuture ==");
        CompletableFuture.supplyAsync(() -> {
            sleepSilently(600);
            return "Hola ";
        }).thenApply(s -> s + "mis ")
          .thenApply(s -> s + "queridos ")
          .thenCompose(s -> CompletableFuture.supplyAsync(() -> {
              sleepSilently(400);
              return s + "amigos y amigas de Java.";
          }))
          .exceptionally(ex -> "Se produjo un error en la cadena: " + ex.getMessage())
          .thenAccept(result -> System.out.println("Resultado final: " + result))
          .join();
    }

    /**
     * Utilidad para dormir sin propagar InterruptedException.
     */
    static void sleepSilently(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
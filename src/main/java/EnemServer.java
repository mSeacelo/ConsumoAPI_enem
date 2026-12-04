import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

public class EnemServer {

    private static final int PORTA = 8080;
    private static final ObjectMapper mapper = new ObjectMapper();
    private static final Map<Integer, String> cache = new ConcurrentHashMap<>();

    public static void main(String[] args) throws Exception {
        HttpServer servidor = HttpServer.create(new InetSocketAddress("localhost", PORTA), 0);
        servidor.createContext("/api/questoes", EnemServer::questoes);
        servidor.createContext("/", EnemServer::pagina);
        servidor.start();
        System.out.println("Servidor no ar: http://localhost:" + PORTA);
    }

    private static void pagina(HttpExchange troca) throws java.io.IOException {
        if (!troca.getRequestURI().getPath().equals("/")) {
            enviar(troca, 404, "text/plain; charset=utf-8", "Não encontrado".getBytes(StandardCharsets.UTF_8));
            return;
        }
        try (InputStream in = EnemServer.class.getResourceAsStream("/web/index.html")) {
            if (in == null) {
                enviar(troca, 500, "text/plain; charset=utf-8",
                        "index.html não encontrado em src/main/resources/web".getBytes(StandardCharsets.UTF_8));
                return;
            }
            enviar(troca, 200, "text/html; charset=utf-8", in.readAllBytes());
        }
    }

    private static void questoes(HttpExchange troca) throws java.io.IOException {
        try {
            int ano = lerAno(troca.getRequestURI().getRawQuery());
            String json = cache.get(ano);
            if (json == null) {
                json = montarJson(ano);
                cache.put(ano, json);
            }
            enviar(troca, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            enviar(troca, 400, "application/json; charset=utf-8", erro(e.getMessage()));
        } catch (Exception e) {
            enviar(troca, 502, "application/json; charset=utf-8", erro("Falha ao consultar a API do ENEM: " + e.getMessage()));
        }
    }

    private static String montarJson(int ano) throws Exception {
        Map<Integer, JsonNode> questoes = new TreeMap<>();
        EnemApiClient.buscarPorPaginas(ano, questoes);
        EnemApiClient.buscarFaltantes(ano, questoes);

        ObjectNode raiz = mapper.createObjectNode();
        raiz.put("ano", ano);
        ArrayNode lista = raiz.putArray("questoes");
        questoes.values().forEach(lista::add);
        ArrayNode faltando = raiz.putArray("faltando");
        for (int i = 136; i <= 180; i++) {
            if (!questoes.containsKey(i)) faltando.add(i);
        }
        return mapper.writeValueAsString(raiz);
    }

    private static int lerAno(String query) {
        if (query != null) {
            for (String par : query.split("&")) {
                if (par.startsWith("ano=")) {
                    try {
                        int ano = Integer.parseInt(par.substring(4));
                        if (ano >= 2009 && ano <= 2100) return ano;
                    } catch (NumberFormatException ignorado) {
                        // cai no erro abaixo
                    }
                }
            }
        }
        throw new IllegalArgumentException("Informe um ano válido, por exemplo ?ano=2022");
    }

    private static byte[] erro(String mensagem) throws java.io.IOException {
        ObjectNode n = mapper.createObjectNode();
        n.put("erro", mensagem);
        return mapper.writeValueAsBytes(n);
    }

    private static void enviar(HttpExchange troca, int status, String tipo, byte[] corpo) throws java.io.IOException {
        troca.getResponseHeaders().set("Content-Type", tipo);
        troca.sendResponseHeaders(status, corpo.length);
        try (var saida = troca.getResponseBody()) {
            saida.write(corpo);
        }
    }
}

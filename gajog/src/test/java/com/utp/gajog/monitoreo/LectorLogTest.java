package com.utp.gajog.monitoreo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LectorLogTest {

    @TempDir
    Path carpeta;

    @Test
    void leeLasUltimasLineasDeUnArchivoGrande() throws Exception {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 5000; i++) {
            sb.append("2026-11-30 10:00:00 | INFO  | linea ").append(i).append('\n');
        }
        Path log = Files.writeString(carpeta.resolve("gajog.log"), sb.toString());
        List<String> ultimas = LectorLog.ultimasLineas(log, 2);
        assertEquals(List.of("2026-11-30 10:00:00 | INFO  | linea 4999", "2026-11-30 10:00:00 | INFO  | linea 5000"), ultimas);
    }

    @Test
    void siElArchivoNoExisteDevuelveListaVacia() {
        assertTrue(LectorLog.ultimasLineas(carpeta.resolve("no-existe.log"), 10).isEmpty());
    }
}

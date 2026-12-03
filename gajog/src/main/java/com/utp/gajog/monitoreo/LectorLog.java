package com.utp.gajog.monitoreo;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Lee las últimas líneas de un archivo de log sin cargarlo completo. */
public final class LectorLog {

    private static final int BLOQUE = 64 * 1024;

    private LectorLog() {
    }

    public static List<String> ultimasLineas(Path archivo, int cantidad) {
        if (cantidad <= 0 || !Files.isRegularFile(archivo)) {
            return List.of();
        }
        try (RandomAccessFile raf = new RandomAccessFile(archivo.toFile(), "r")) {
            long largo = raf.length();
            long inicio = Math.max(0, largo - BLOQUE);
            byte[] datos = new byte[(int) (largo - inicio)];
            raf.seek(inicio);
            raf.readFully(datos);
            List<String> lineas = new ArrayList<>(Arrays.asList(
                    new String(datos, StandardCharsets.UTF_8).split("\\r?\\n")));
            if (inicio > 0 && !lineas.isEmpty()) {
                lineas.removeFirst(); // la primera puede estar cortada
            }
            lineas.removeIf(String::isBlank);
            int desde = Math.max(0, lineas.size() - cantidad);
            return List.copyOf(lineas.subList(desde, lineas.size()));
        } catch (IOException e) {
            return List.of("No se pudo leer el log: " + e.getMessage());
        }
    }
}

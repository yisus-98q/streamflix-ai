package com.streamflix.engine;

import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.data.DatasetGenerator;
import com.streamflix.engine.eval.Evaluator;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Linea de comandos del motor: genera el dataset ficticio y ejecuta la evaluacion completa.
 *   mvnw -pl recommendation-engine exec:java -Dexec.args="../datasets ../tests/resultados"
 */
public class EngineCli {
    public static void main(String[] args) throws Exception {
        Path data = Path.of(args.length > 0 ? args[0] : "datasets");
        Path out = Path.of(args.length > 1 ? args[1] : "tests/resultados");
        DataStore store = DatasetGenerator.generateDefault();
        store.writeCsv(data);
        System.out.printf("Dataset ficticio: %d usuarios, %d títulos, %d interacciones -> %s%n",
                store.users().size(), store.titles().size(), store.allInteractions().size(), data.toAbsolutePath());

        Evaluator.Report r = new Evaluator(10, 5, DatasetGenerator.DEFAULT_SEED).run(store);
        Files.createDirectories(out);
        String md = ReportFormat.markdown(r);
        Files.writeString(out.resolve("evaluacion.md"), md);
        System.out.println(md);
        System.out.println(String.format(Locale.ROOT, "Evaluación completa en %.1f s -> %s", r.totalMs() / 1000.0, out.toAbsolutePath()));
    }
}

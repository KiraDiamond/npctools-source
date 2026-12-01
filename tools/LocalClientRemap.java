import java.nio.file.Path;
import net.fabricmc.loader.impl.lib.mappingio.MappingReader;
import net.fabricmc.loader.impl.lib.mappingio.tree.MemoryMappingTree;
import net.fabricmc.loader.impl.lib.tinyremapper.OutputConsumerPath;
import net.fabricmc.loader.impl.lib.tinyremapper.TinyRemapper;
import net.fabricmc.loader.impl.lib.tinyremapper.TinyUtils;

public class LocalClientRemap {
    public static void main(String[] args) throws Exception {
        var mappings = new MemoryMappingTree();
        MappingReader.read(Path.of(args[1]), mappings);
        var mapper = TinyRemapper.newRemapper((level, message) -> System.err.println(message))
                .withMappings(TinyUtils.createMappingProvider(mappings, "official", "intermediary"))
                .build();
        try (var target = new OutputConsumerPath.Builder(Path.of(args[2])).build()) {
            var tag = mapper.createInputTag();
            mapper.readInputsAsync(tag, Path.of(args[0])).join();
            mapper.apply(target, tag);
        } finally {
            mapper.finish();
        }
    }
}
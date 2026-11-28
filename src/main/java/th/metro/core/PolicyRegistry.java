package th.metro.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Loads policies from a pipe-separated file:
 * id|DEPT|Name|minStage|costPerLevel|MOD=v;MOD=v|BUILDING:share,BUILDING:share
 */
public final class PolicyRegistry {
    private final Map<String, PolicyDef> byId = new LinkedHashMap<>();

    public static PolicyRegistry load(InputStream in) throws IOException {
        PolicyRegistry r = new PolicyRegistry();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            int n = 0;
            while ((line = br.readLine()) != null) {
                n++;
                line = line.strip();
                if (line.isEmpty() || line.startsWith("#")) continue;
                r.parse(line, n);
            }
        }
        return r;
    }

    public static PolicyRegistry load(Path p) throws IOException {
        try (InputStream in = Files.newInputStream(p)) {
            return load(in);
        }
    }

    public static PolicyRegistry loadBundled() throws IOException {
        try (InputStream in = PolicyRegistry.class.getResourceAsStream("/data/metro/policies.tsv")) {
            if (in == null) throw new IOException("policies.tsv missing from jar");
            return load(in);
        }
    }

    private void parse(String line, int lineNo) {
        String[] f = line.split("\\|", -1);
        if (f.length < 7) throw new IllegalArgumentException("policies line " + lineNo + ": need 7 fields");
        Map<Mod, Double> mods = new EnumMap<>(Mod.class);
        if (!f[5].isBlank()) {
            for (String kv : f[5].split(";")) {
                String[] p = kv.split("=");
                mods.put(Mod.valueOf(p[0].strip()), Double.parseDouble(p[1]));
            }
        }
        Map<BuildingType, Double> build = new EnumMap<>(BuildingType.class);
        if (!f[6].isBlank()) {
            for (String kv : f[6].split(",")) {
                String[] p = kv.split(":");
                build.put(BuildingType.valueOf(p[0].strip()), Double.parseDouble(p[1]));
            }
        }
        PolicyDef d = new PolicyDef(f[0].strip(), Dept.valueOf(f[1].strip()), f[2].strip(),
                Integer.parseInt(f[3].strip()), Double.parseDouble(f[4].strip()), mods, build);
        if (byId.put(d.id(), d) != null) throw new IllegalArgumentException("duplicate policy " + d.id());
    }

    public PolicyDef get(String id) {
        return byId.get(id);
    }

    public Collection<PolicyDef> all() {
        return byId.values();
    }

    public List<PolicyDef> forDept(Dept d) {
        List<PolicyDef> out = new ArrayList<>();
        for (PolicyDef p : byId.values()) if (p.dept() == d) out.add(p);
        return out;
    }
}

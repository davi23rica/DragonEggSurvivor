package dev.dragonegg.dragonEggSurvivor;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.logging.Logger;

/**
 * 파일이 저장 도중 깨지지 않도록 임시 파일에 먼저 쓰고 교체하는 저장 도우미입니다.
 */
public final class AtomicYaml {

    private AtomicYaml() {
    }

    public static void save(YamlConfiguration yml, File target, Logger logger) {
        File folder = target.getParentFile();
        if (folder != null && !folder.exists() && !folder.mkdirs()) {
            logger.severe("데이터 폴더를 만들 수 없습니다: " + folder);
            return;
        }
        File tmp = new File(folder, target.getName() + ".tmp");
        try {
            yml.save(tmp);
            try {
                Files.move(tmp.toPath(), target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFailed) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            logger.severe(target.getName() + " 저장 실패: " + e.getMessage());
        }
    }
}
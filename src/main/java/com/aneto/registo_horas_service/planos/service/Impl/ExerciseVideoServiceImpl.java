package com.aneto.registo_horas_service.planos.service.Impl;

import com.aneto.registo_horas_service.planos.dto.CachedExercise;
import com.aneto.registo_horas_service.planos.dto.ExerciseCatalogItemDTO;
import com.aneto.registo_horas_service.planos.modelos.TrainingValidator;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import com.aneto.registo_horas_service.planos.service.ExerciseCatalogCacheService;
import com.aneto.registo_horas_service.planos.service.ExerciseVideoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExerciseVideoServiceImpl implements ExerciseVideoService {

    private final ExerciseCatalogCacheService cacheService;
    private final ExerciseRepository exercises;

    @Qualifier("r2Presigner")
    private final S3Presigner r2Presigner;

    @Value("${r2.bucket-name}")
    private String bucketName;

    @Value("${r2.url-expiration-minutes:30}")
    private long urlExpirationMinutes;

    @Value("${r2.video-base-url}")
    private String videoBaseUrl;

    @Value("${r2.video-path-prefix:exercicios}")
    private String videoPathPrefix;

    private String normalizeCategory(String rawCategory) {
        String normalized = TrainingValidator.normalizeMuscleGroup(rawCategory);
        return (normalized == null || normalized.isBlank()) ? "GERAL" : normalized;
    }

    @Override
    public String getVideoUrl(String exerciseName) {
        if (exerciseName == null || exerciseName.isBlank()) return "";

        String normalizedKey = exerciseName.trim().toUpperCase();
        CachedExercise exercise = cacheService.loadExerciseMap().get(normalizedKey);

        if (exercise == null || exercise.videoUrl() == null || exercise.videoUrl().isBlank()) {
            log.warn("[ALERT-VIDEO-MISSING] O exercício '{}' foi prescrito mas NÃO EXISTE na tabela 'exercicio'!", exerciseName);
            return "";
        }

        String objectKey = exercise.videoUrl();

        if (objectKey.startsWith("http://") || objectKey.startsWith("https://")) {
            return objectKey;
        }

        return buildPublicUrl(objectKey);
    }

    private String buildPublicUrl(String objectKey) {
        String base = videoBaseUrl.endsWith("/")
                ? videoBaseUrl.substring(0, videoBaseUrl.length() - 1)
                : videoBaseUrl;

        String key = objectKey.startsWith("/") ? objectKey.substring(1) : objectKey;

        boolean jaTemPrefixo = videoPathPrefix != null && !videoPathPrefix.isBlank()
                && key.toLowerCase().startsWith(videoPathPrefix.toLowerCase() + "/");

        String path = jaTemPrefixo || videoPathPrefix == null || videoPathPrefix.isBlank()
                ? key
                : videoPathPrefix + "/" + key;

        return base + "/" + path;
    }

    @Override
    public Map<String, List<String>> getExerciseDictionary() {
        return cacheService.loadExerciseMap().values().stream()
                .collect(Collectors.groupingBy(
                        e -> normalizeCategory(e.category()),
                        Collectors.mapping(CachedExercise::name, Collectors.toList())
                ));
    }

    private String generatePresignedUrl(String objectKey) {
        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(bucketName)
                .key(objectKey)
                .build();

        GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(urlExpirationMinutes))
                .getObjectRequest(getObjectRequest)
                .build();

        return r2Presigner.presignGetObject(presignRequest).url().toString();
    }

    @Override
    public void evictCache(String exerciseName) {
        cacheService.evictAllExercisesCache(exerciseName);
    }

    @Override
    public String buildFallbackUrl(String name) {
        return "https://www.youtube.com/results?search_query=" + name.trim().replace(" ", "+");
    }

    @Override
    public List<ExerciseCatalogItemDTO> getExerciseCatalog() {
        return exercises.findAll().stream().map(this::catalogItem)
                .sorted(Comparator.comparing(ExerciseCatalogItemDTO::category)
                        .thenComparing(ExerciseCatalogItemDTO::name))
                .toList();
    }

    @Override
    public Optional<ExerciseCatalogItemDTO> getCatalogItem(long id) {
        return exercises.findById(id).map(this::catalogItem);
    }

    @Override
    public Optional<ExerciseCatalogItemDTO> getCatalogItem(String exactName) {
        return exercises.findByName(exactName).map(this::catalogItem);
    }

    private ExerciseCatalogItemDTO catalogItem(Exercises exercise) {
        String reference = exercise.getVideoUrl();
        String url = reference == null || reference.isBlank() ? ""
                : reference.startsWith("http://") || reference.startsWith("https://") ? reference : buildPublicUrl(reference);
        return new ExerciseCatalogItemDTO(exercise.getName(), normalizeCategory(exercise.getCategory()),
                exercise.getSubcategory(), url, exercise.getClinicalIndications(), exercise.getId());
    }

    @Override
    public Map<String, Map<String, List<String>>> getExerciseDictionaryComSubcategoria() {
        return cacheService.loadExerciseMap().values().stream()
                .collect(Collectors.groupingBy(
                        e -> normalizeCategory(e.category()),
                        Collectors.groupingBy(
                                e -> (e.subcategory() == null || e.subcategory().isBlank())
                                        ? "GERAL" : e.subcategory().trim(),
                                Collectors.mapping(CachedExercise::name, Collectors.toList())
                        )
                ));
    }
}

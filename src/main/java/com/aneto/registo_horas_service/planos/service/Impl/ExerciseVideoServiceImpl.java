package com.aneto.registo_horas_service.planos.service.Impl;

import com.aneto.registo_horas_service.planos.mapper.ExerciseVideoMapper;
import com.aneto.registo_horas_service.planos.dto.ExerciseCatalogItemDTO;
import com.aneto.registo_horas_service.planos.modelos.TrainingValidator;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import com.aneto.registo_horas_service.planos.service.ExerciseCatalogCacheService;
import com.aneto.registo_horas_service.planos.dto.CachedExercise;
import com.aneto.registo_horas_service.planos.service.ExerciseVideoService;
import com.aneto.registo_horas_service.planos.service.ExerciseVideoReviewService;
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
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExerciseVideoServiceImpl implements ExerciseVideoService {

    private final ExerciseCatalogCacheService cacheService;
    private final ExerciseRepository exercises;
    private final ExerciseCatalogMetadataRepository classifications;
    private final ExerciseVideoReviewService videoReviews;

    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private com.aneto.registo_horas_service.planos.service.TechnicalCatalogue technical;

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

        var candidates = exercises.findByNormalizedName(exerciseName);
        if (candidates.size()!=1) return "";
        var states = videoReviews.statuses(candidates);
        if (states.values().stream().anyMatch(ExerciseVideoReviewService.Status::blocked)) return "";
        var exercise = candidates.stream().filter(item -> item.getName().equals(exerciseName)).findFirst()
                .orElse(candidates.getFirst());
        return catalogItem(exercise, states.get(exercise.getId())).videoUrl();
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
        return "";
    }

    @Override
    public List<ExerciseCatalogItemDTO> getExerciseCatalog() {
        var catalogue = exercises.findAll();
        var statuses = videoReviews.statuses(catalogue);
        var equipment = classifications.findAllByStateOrderByExerciseId(ExerciseCatalogMetadata.State.VERIFIED)
                .stream().filter(row -> row.getMetadata()!=null && row.getMetadata().equipment()!=null)
                .collect(Collectors.toMap(ExerciseCatalogMetadata::getExerciseId,
                        row -> row.getMetadata().equipmentForDisplay(row.getExerciseId())));
        // Catalogue labels describe the exercise. They never grant clinical eligibility.
        exercises.professionalRows().forEach(row -> equipment.putIfAbsent(row.getId(), row.getEquipment()));
        if(technical!=null) technical.displayEquipment(catalogue,classifications.findAll()).forEach(equipment::putIfAbsent);
        return catalogue.stream().filter(e -> !e.isArchived()).map(exercise ->
                catalogItem(exercise, statuses.get(exercise.getId()), equipment.get(exercise.getId())))
                .sorted(Comparator.comparing(ExerciseCatalogItemDTO::category)
                        .thenComparing(ExerciseCatalogItemDTO::name))
                .toList();
    }

    @Override
    public Optional<ExerciseCatalogItemDTO> getCatalogItem(long id) {
        return exercises.findById(id).map(exercise -> catalogItem(exercise, videoReviews.statuses(List.of(exercise)).get(id)));
    }

    @Override
    public Optional<ExerciseCatalogItemDTO> getCatalogItem(String exactName) {
        return exercises.findByName(exactName).map(exercise ->
                catalogItem(exercise, videoReviews.statuses(List.of(exercise)).get(exercise.getId())));
    }

    private ExerciseCatalogItemDTO catalogItem(Exercises exercise, ExerciseVideoReviewService.Status status) {
        var id = exercise.getId();
        var equipment = classifications.findById(id)
                .filter(row -> row.getState() == ExerciseCatalogMetadata.State.VERIFIED)
                .map(ExerciseCatalogMetadata::getMetadata)
                .map(metadata -> metadata.equipmentForDisplay(id))
                .or(() -> exercises.catalogEquipment(id));
        return catalogItem(exercise, status, equipment.orElse(null));
    }

    private ExerciseCatalogItemDTO catalogItem(Exercises exercise, ExerciseVideoReviewService.Status status, String equipment) {
        String reference = exercise.getVideoUrl();
        String url = status.blocked() ? "" : ExerciseVideoMapper.resolve(reference,videoBaseUrl);
        if (reference!=null && reference.matches("/api/v1/planos/studio-media/"+exercise.getId()+"/[a-f0-9]{64}")
                && status.state().name().equals("CONTENT_VERIFIED")) url=reference;
        return new ExerciseCatalogItemDTO(exercise.getName(), normalizeCategory(exercise.getCategory()),
                exercise.getSubcategory(), url, exercise.getClinicalIndications(), exercise.getId(), status.state(), equipment);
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

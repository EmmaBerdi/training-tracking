package com.training.tracking.service;

import com.training.tracking.domain.Block;
import com.training.tracking.domain.Day;
import com.training.tracking.domain.Exercise;
import com.training.tracking.domain.IntervalTimer;
import com.training.tracking.domain.SessionType;
import com.training.tracking.domain.User;
import com.training.tracking.domain.WarmupItem;
import com.training.tracking.dto.PlanExportRequest;
import com.training.tracking.repository.BlockRepository;
import com.training.tracking.repository.DayRepository;
import com.training.tracking.repository.ExerciseRepository;
import com.training.tracking.repository.IntervalTimerRepository;
import com.training.tracking.repository.SessionTypeRepository;
import com.training.tracking.repository.UserRepository;
import com.training.tracking.repository.WarmupItemRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Reads the plans a PDF export prints, only ever from the caller's own. */
@Service
public class PlanExportService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final DayRepository dayRepository;
    private final BlockRepository blockRepository;
    private final ExerciseRepository exerciseRepository;
    private final SessionTypeRepository sessionTypeRepository;
    private final IntervalTimerRepository timerRepository;
    private final WarmupItemRepository warmupItemRepository;
    private final UserRepository userRepository;
    private final BlockKindService blockKindService;
    private final ZoneId zone;

    public PlanExportService(DayRepository dayRepository,
                             BlockRepository blockRepository,
                             ExerciseRepository exerciseRepository,
                             SessionTypeRepository sessionTypeRepository,
                             IntervalTimerRepository timerRepository,
                             WarmupItemRepository warmupItemRepository,
                             UserRepository userRepository,
                             BlockKindService blockKindService,
                             @Value("${app.plan-export.zone}") ZoneId zone) {
        this.dayRepository = dayRepository;
        this.blockRepository = blockRepository;
        this.exerciseRepository = exerciseRepository;
        this.sessionTypeRepository = sessionTypeRepository;
        this.timerRepository = timerRepository;
        this.warmupItemRepository = warmupItemRepository;
        this.userRepository = userRepository;
        this.blockKindService = blockKindService;
        this.zone = zone;
    }

    /** Today in the export's zone, which dates the document and names the file. */
    public LocalDate today() {
        return LocalDate.now(zone);
    }

    /**
     * The document for the requested plans, in the user's plan order. A key the user has no plan
     * for, someone else's included, is refused as a whole rather than printed without it.
     */
    @Transactional(readOnly = true)
    public PlanPdfLayout.Document document(Long userId, PlanExportRequest request, LocalDate date) {
        Set<String> keys = new HashSet<>(request.dayKeys());
        List<Day> days = dayRepository.findAllByUserIdOrderByPosition(userId).stream()
                .filter(d -> keys.contains(d.getDayKey()))
                .toList();
        if (days.size() != keys.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown day id");
        }
        Set<Long> dayIds = days.stream().map(Day::getId).collect(Collectors.toSet());

        Map<Long, List<Exercise>> exercisesByBlock = new LinkedHashMap<>();
        for (Exercise ex : exerciseRepository.findAllByBlock_UserIdOrderByPosition(userId)) {
            exercisesByBlock.computeIfAbsent(ex.getBlock().getId(), k -> new ArrayList<>()).add(ex);
        }
        Map<Long, String> timerNames = timerRepository.findAllByUserIdOrderById(userId).stream()
                .collect(Collectors.toMap(IntervalTimer::getId, IntervalTimer::getName));
        Map<Long, List<PlanPdfRows.Section>> sectionsByDay = new LinkedHashMap<>();
        BlockKindService.Visible kinds = blockKindService.visible(userId);
        for (Block b : blockRepository.findAllByUserIdOrderByPosition(userId)) {
            if (dayIds.contains(b.getDay().getId())) {
                sectionsByDay.computeIfAbsent(b.getDay().getId(), k -> new ArrayList<>())
                        .add(PlanPdfRows.section(b, kinds.byId(b.getBlockKindId()),
                                exercisesByBlock.getOrDefault(b.getId(), List.of()), timerNames));
            }
        }

        Map<Long, String> typeLabels = sessionTypeRepository.findAllByUserIdIsNullOrUserId(userId).stream()
                .collect(Collectors.toMap(SessionType::getId, SessionType::getLabel));
        List<PlanPdfLayout.Plan> plans = days.stream()
                .map(d -> new PlanPdfLayout.Plan(d.getTitle(), d.getShortLabel(),
                        typeLabels.getOrDefault(d.getSessionTypeId(), ""),
                        sectionsByDay.getOrDefault(d.getId(), List.of())))
                .toList();
        List<String> warmup = request.warmup()
                ? warmupItemRepository.findAllByUserIdOrderByPosition(userId).stream().map(WarmupItem::getText).toList()
                : List.of();
        String userName = userRepository.findById(userId).map(User::getDisplayName).orElse(null);
        return new PlanPdfLayout.Document(plans, warmup, request.notes(), request.logColumns(),
                DATE.format(date), userName);
    }
}

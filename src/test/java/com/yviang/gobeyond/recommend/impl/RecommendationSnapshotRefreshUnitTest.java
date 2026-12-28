package com.yviang.gobeyond.recommend.impl;

import com.yviang.gobeyond.entity.*;
import com.yviang.gobeyond.mapper.*;
import com.yviang.gobeyond.recommend.dto.BehaviorEventRequest;
import com.yviang.gobeyond.recommend.dto.PersonalizedRecommendationResponse;
import com.yviang.gobeyond.recommend.dto.RecommendQuery;
import com.yviang.gobeyond.recommend.dto.RecommendedTourVO;
import com.yviang.gobeyond.recommend.engine.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 推荐引擎快照刷新稳定性定向测试：
 * 覆盖高频行为写入与全局快照解耦、突发失效合并限流、TTL 到期更新时效、
 * 重建失败保留上一版可用快照、单飞并发重建以及原推荐口径不变性。
 */
@ExtendWith(MockitoExtension.class)
class RecommendationSnapshotRefreshUnitTest {

    @Mock
    private TourMapper tourMapper;
    @Mock
    private DestinationMapper destinationMapper;
    @Mock
    private TagMapper tagMapper;
    @Mock
    private OrderMapper orderMapper;
    @Mock
    private InquiryMapper inquiryMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private UserBehaviorLogMapper userBehaviorLogMapper;
    @Mock
    private UserFavoriteMapper userFavoriteMapper;

    private RecommendationServiceImpl service;
    private List<Tour> tours;
    private List<Destination> destinations;

    @BeforeEach
    void setUp() {
        TourFeatureExtractor featureExtractor = new TourFeatureExtractor();
        ImplicitFeedbackProfiler profiler = new ImplicitFeedbackProfiler();
        ItemCfEngine itemCfEngine = new ItemCfEngine();
        HybridRecommender hybridRecommender = new HybridRecommender(
                featureExtractor, profiler, itemCfEngine,
                new DiversityReranker(featureExtractor), new ExplanationGenerator()
        );
        service = new RecommendationServiceImpl(
                tourMapper, destinationMapper, tagMapper, orderMapper, inquiryMapper,
                userMapper, userBehaviorLogMapper, userFavoriteMapper,
                featureExtractor, profiler, itemCfEngine, hybridRecommender
        );

        destinations = List.of(
                buildDest(1L, "三亚", "海南省", "11月-次年4月"),
                buildDest(9L, "江南乌镇", "浙江省", "3月-5月、9月-11月"),
                buildDest(10L, "川西稻城亚丁", "四川省", "5月-6月、9月-10月")
        );
        tours = List.of(
                buildTour(1L, 1L, "三亚", "三亚亚龙湾蔚蓝海岛5日纯玩游", "3299", 5, 412, 1),
                buildTour(9L, 9L, "江南乌镇", "江南乌镇西塘水乡3日亲子人文游", "1699", 3, 492, 2),
                buildTour(10L, 10L, "川西稻城亚丁", "川西稻城亚丁三神山6日户外轻徒步", "4499", 6, 421, 3)
        );

        doReturn(tours).when(tourMapper).selectAllActive();
        doReturn(destinations).when(destinationMapper).selectAllActive();
        lenient().when(tagMapper.selectByTourIds(any())).thenReturn(List.of(
                entityTag(1L, 17L, "海岛度假"),
                entityTag(9L, 29L, "人文古镇"),
                entityTag(10L, 27L, "户外轻徒步")
        ));
        lenient().when(tagMapper.selectByDestinationIds(any())).thenReturn(List.of(
                entityTag(1L, 1L, "海滩"),
                entityTag(9L, 18L, "水乡"),
                entityTag(10L, 13L, "雪山")
        ));
        lenient().when(orderMapper.selectValidOrdersForRecommendation()).thenReturn(Collections.emptyList());
        lenient().when(inquiryMapper.selectUserInquiriesForRecommendation()).thenReturn(Collections.emptyList());
        lenient().when(userFavoriteMapper.selectAllForRecommendation()).thenReturn(Collections.emptyList());
        lenient().when(userBehaviorLogMapper.selectRecentForRecommendation(any())).thenReturn(Collections.emptyList());
        lenient().when(userBehaviorLogMapper.insert(any(UserBehaviorLog.class))).thenReturn(1);
    }

    @Test
    void highFrequencyBehaviorReporting_doesNotInvalidateOrRebuildGlobalSnapshot() {
        RecommendationServiceImpl.EngineSnapshot warm = service.getOrLoadSnapshot();
        verify(tourMapper, times(1)).selectAllActive();

        int events = 200;
        for (int i = 0; i < events; i++) {
            BehaviorEventRequest event = new BehaviorEventRequest();
            event.setActionType("click_rec");
            event.setTargetType("tour");
            event.setTargetId(1L);
            assertTrue(service.recordBehavior(null, "vis-stress-1", event));
        }

        verify(userBehaviorLogMapper, times(events)).insert(any(UserBehaviorLog.class));
        verify(tourMapper, times(1)).selectAllActive();
        assertSame(warm, service.getOrLoadSnapshot(), "高频行为上报不得触发全局快照失效");
    }

    @Test
    void rapidInvalidations_coalesceIntoSingleRefreshAndApplyCatalogUpdateOnNextRead() {
        RecommendationServiceImpl.EngineSnapshot first = service.getOrLoadSnapshot();
        doReturn(new ArrayList<>(List.of(
                tours.get(0), tours.get(1), tours.get(2),
                buildTour(11L, 9L, "江南乌镇", "乌镇西塘夜游2日慢游", "1299", 2, 260, 4)
        ))).when(tourMapper).selectAllActive();

        for (int i = 0; i < 100; i++) {
            service.invalidateCache();
        }

        RecommendationServiceImpl.EngineSnapshot refreshed = service.getOrLoadSnapshot();
        assertNotSame(first, refreshed);
        assertEquals(4, refreshed.activeTours.size(), "显式失效应在下一次读取时反映最新目录数据");
        verify(tourMapper, times(2)).selectAllActive();

        // 冷却窗口内的进一步失效被合并，不产生额外全量重建
        for (int i = 0; i < 50; i++) {
            service.invalidateCache();
        }
        assertSame(refreshed, service.getOrLoadSnapshot());
        verify(tourMapper, times(2)).selectAllActive();
    }

    @Test
    void ttlExpiry_refreshesSnapshotWithoutExplicitInvalidation() throws Exception {
        RecommendationServiceImpl.EngineSnapshot first = service.getOrLoadSnapshot();
        Field loadedAt = RecommendationServiceImpl.EngineSnapshot.class.getDeclaredField("loadedAtMillis");
        loadedAt.setAccessible(true);
        loadedAt.setLong(first, System.currentTimeMillis() - RecommendationServiceImpl.SNAPSHOT_TTL_MILLIS - 1000L);

        RecommendationServiceImpl.EngineSnapshot refreshed = service.getOrLoadSnapshot();
        assertNotSame(first, refreshed, "超过 TTL 后应自动刷新以控制数据陈旧度");
        verify(tourMapper, times(2)).selectAllActive();
    }

    @Test
    void failedRebuild_keepsLastUsableSnapshotAndBacksOffBeforeRetry() throws Exception {
        RecommendationServiceImpl.EngineSnapshot usable = service.getOrLoadSnapshot();
        doThrow(new RuntimeException("db temporarily unavailable")).when(tourMapper).selectAllActive();

        service.invalidateCache();
        assertSame(usable, service.getOrLoadSnapshot(), "重建失败时应继续服务上一版可用快照");
        assertSame(usable, service.getOrLoadSnapshot(), "冷却期内不得因失败触发重试风暴");
        verify(tourMapper, times(2)).selectAllActive();

        long eligibleTimestamp = System.currentTimeMillis()
                - RecommendationServiceImpl.SNAPSHOT_REFRESH_COOLDOWN_MILLIS - 1000L;
        for (String fieldName : List.of("lastFailedRefreshMillis", "lastInvalidationRefreshMillis")) {
            Field field = RecommendationServiceImpl.class.getDeclaredField(fieldName);
            field.setAccessible(true);
            field.setLong(service, eligibleTimestamp);
        }
        doReturn(tours).when(tourMapper).selectAllActive();

        RecommendationServiceImpl.EngineSnapshot recovered = service.getOrLoadSnapshot();
        assertNotSame(usable, recovered);
        assertEquals(3, recovered.activeTours.size());
    }

    @Test
    void concurrentInvalidations_singleFlightRebuild() throws Exception {
        service.getOrLoadSnapshot();
        int threads = 12;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<RecommendationServiceImpl.EngineSnapshot>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    service.invalidateCache();
                    return service.getOrLoadSnapshot();
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            for (Future<RecommendationServiceImpl.EngineSnapshot> future : futures) {
                assertNotNull(future.get(10, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }
        // 并发失效只应触发一次额外全量重建
        verify(tourMapper, times(2)).selectAllActive();
    }

    @Test
    void recommendationSemantics_remainIdenticalAcrossHighFrequencyWritesAndRefresh() {
        RecommendQuery query = new RecommendQuery();
        query.setLimit(3);
        query.setMonth(12);
        PersonalizedRecommendationResponse before = service.recommendForUser(null, "vis-semantics", query);
        assertEquals(3, before.getItems().size());

        for (int i = 0; i < 100; i++) {
            BehaviorEventRequest event = new BehaviorEventRequest();
            event.setActionType("compare");
            event.setTargetType("tour");
            event.setTargetId(10L);
            assertTrue(service.recordBehavior(null, "vis-semantics", event));
        }
        assertRecommendationEquals(before, service.recommendForUser(null, "vis-semantics", query));

        service.invalidateCache();
        assertRecommendationEquals(before, service.recommendForUser(null, "vis-semantics", query));
        verify(tourMapper, times(2)).selectAllActive();
    }

    private void assertRecommendationEquals(PersonalizedRecommendationResponse expected,
                                            PersonalizedRecommendationResponse actual) {
        assertEquals(expected.getStrategy(), actual.getStrategy());
        assertEquals(expected.isPersonalized(), actual.isPersonalized());
        assertEquals(expected.getSubtitle(), actual.getSubtitle());
        assertEquals(expected.getItems().size(), actual.getItems().size());
        for (int i = 0; i < expected.getItems().size(); i++) {
            RecommendedTourVO e = expected.getItems().get(i);
            RecommendedTourVO a = actual.getItems().get(i);
            assertEquals(e.getTour().getId(), a.getTour().getId());
            assertEquals(e.getMatchScore(), a.getMatchScore(), 1e-9);
            assertEquals(e.getReasonCode(), a.getReasonCode());
            assertEquals(e.getReasonText(), a.getReasonText());
            assertEquals(e.getMatchTags(), a.getMatchTags());
        }
    }

    private Destination buildDest(Long id, String name, String province, String bestTime) {
        Destination d = new Destination();
        d.setId(id);
        d.setName(name);
        d.setProvince(province);
        d.setBestTime(bestTime);
        d.setPrice(new BigDecimal("2999"));
        d.setDuration("5天4晚");
        d.setRating(new BigDecimal("4.8"));
        d.setStatus(1);
        d.setIsDeleted(0);
        return d;
    }

    private Tour buildTour(Long id, Long destId, String destName, String title, String price,
                           int days, int bookingCount, int sortOrder) {
        Tour t = new Tour();
        t.setId(id);
        t.setDestinationId(destId);
        t.setDestinationName(destName);
        t.setTitle(title);
        t.setPrice(new BigDecimal(price));
        t.setDurationDays(days);
        t.setDuration(days + "天" + (days - 1) + "晚");
        t.setMaxGroupSize(12);
        t.setRating(new BigDecimal("4.9"));
        t.setBookingCount(bookingCount);
        t.setReviewCount(bookingCount / 2);
        t.setViewCount(bookingCount * 4);
        t.setSortOrder(sortOrder);
        t.setStatus(1);
        t.setIsDeleted(0);
        return t;
    }

    private EntityTag entityTag(Long targetId, Long tagId, String name) {
        EntityTag et = new EntityTag();
        et.setTargetId(targetId);
        et.setId(tagId);
        et.setName(name);
        et.setType("tour");
        et.setCreateTime(LocalDateTime.now());
        return et;
    }
}

package com.yviang.gobeyond;

import com.yviang.gobeyond.entity.Destination;
import com.yviang.gobeyond.entity.EntityTag;
import com.yviang.gobeyond.entity.Tag;
import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.entity.UserBehaviorLog;
import com.yviang.gobeyond.entity.UserFavorite;
import com.yviang.gobeyond.favorite.dto.FavoriteListResponse;
import com.yviang.gobeyond.favorite.dto.FavoriteSyncItem;
import com.yviang.gobeyond.favorite.dto.FavoriteSyncRequest;
import com.yviang.gobeyond.favorite.impl.FavoriteServiceImpl;
import com.yviang.gobeyond.mapper.DestinationMapper;
import com.yviang.gobeyond.mapper.TagMapper;
import com.yviang.gobeyond.mapper.TourMapper;
import com.yviang.gobeyond.mapper.UserBehaviorLogMapper;
import com.yviang.gobeyond.mapper.UserFavoriteMapper;
import com.yviang.gobeyond.service.impl.DestinationServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 目的地与收藏数据访问 N+1 消除回归测试：断言批量 Mapper 仅调用一次、逐条查询零调用、空列表不生成查询。
 */
@ExtendWith(MockitoExtension.class)
class DataAccessBatchQueryUnitTest {

    @Mock
    private DestinationMapper destinationMapper;
    @Mock
    private TourMapper tourMapper;
    @Mock
    private TagMapper tagMapper;
    @Mock
    private UserFavoriteMapper userFavoriteMapper;
    @Mock
    private UserBehaviorLogMapper userBehaviorLogMapper;

    private static Destination destination(Long id) {
        Destination d = new Destination();
        d.setId(id);
        d.setName("目的地" + id);
        d.setStatus(1);
        d.setIsDeleted(0);
        return d;
    }

    private static Tour tour(Long id, Long destinationId) {
        Tour t = new Tour();
        t.setId(id);
        t.setDestinationId(destinationId);
        t.setTitle("线路" + id);
        t.setStatus(1);
        t.setIsDeleted(0);
        return t;
    }

    private static EntityTag entityTag(Long targetId, Long tagId, String name, String type) {
        EntityTag et = new EntityTag();
        et.setTargetId(targetId);
        et.setId(tagId);
        et.setName(name);
        et.setType(type);
        return et;
    }

    private static UserFavorite favorite(String type, Long targetId) {
        UserFavorite f = new UserFavorite();
        f.setUserId(42L);
        f.setTargetType(type);
        f.setTargetId(targetId);
        return f;
    }

    @Test
    void destinationList_usesSingleBatchTagQuery_andNeverQueriesTagsInLoop() {
        DestinationServiceImpl service = new DestinationServiceImpl(destinationMapper, tourMapper, tagMapper);
        when(destinationMapper.selectAllActive()).thenReturn(List.of(destination(1L), destination(2L), destination(3L)));
        when(tagMapper.selectByDestinationIds(anyList())).thenReturn(List.of(
                entityTag(1L, 11L, "海滩", "destination"),
                entityTag(2L, 12L, "雪山", "destination")
        ));

        List<Destination> result = service.getAllActive();

        assertEquals(3, result.size());
        assertEquals(1, result.get(0).getTags().size());
        assertEquals("海滩", result.get(0).getTags().get(0).getName());
        assertEquals("雪山", result.get(1).getTags().get(0).getName());
        assertTrue(result.get(2).getTags().isEmpty());

        ArgumentCaptor<List<Long>> idsCaptor = ArgumentCaptor.forClass(List.class);
        verify(tagMapper, times(1)).selectByDestinationIds(idsCaptor.capture());
        assertEquals(List.of(1L, 2L, 3L), idsCaptor.getValue());
        verify(tagMapper, never()).selectByDestinationId(anyLong());
        verify(destinationMapper, never()).selectDestinationTags(anyLong());
    }

    @Test
    void destinationDetail_batchesTourTags_andProtectsEmptyTours() {
        DestinationServiceImpl service = new DestinationServiceImpl(destinationMapper, tourMapper, tagMapper);
        when(destinationMapper.selectById(1L)).thenReturn(destination(1L));
        when(destinationMapper.selectDestinationTags(1L)).thenReturn(List.of(new Tag()));
        when(tourMapper.selectByDestinationId(1L)).thenReturn(List.of(tour(10L, 1L), tour(11L, 1L)));
        when(tagMapper.selectByTourIds(anyList())).thenReturn(List.of(
                entityTag(10L, 21L, "亲子", "tour"),
                entityTag(11L, 22L, "徒步", "tour")
        ));

        Destination detail = service.getById(1L);

        assertNotNull(detail);
        assertEquals(2, detail.getTours().size());
        assertEquals("亲子", detail.getTours().get(0).getTags().get(0).getName());
        assertEquals("徒步", detail.getTours().get(1).getTags().get(0).getName());
        ArgumentCaptor<List<Long>> idsCaptor = ArgumentCaptor.forClass(List.class);
        verify(tagMapper, times(1)).selectByTourIds(idsCaptor.capture());
        assertEquals(List.of(10L, 11L), idsCaptor.getValue());
        verify(tagMapper, never()).selectByTourId(anyLong());
        verify(tourMapper, times(1)).selectByDestinationId(1L);

        // 空列表保护：无线路时不得调用任何标签批量查询（避免 IN ()）
        reset(tagMapper, tourMapper);
        when(tourMapper.selectByDestinationId(2L)).thenReturn(List.of());
        when(destinationMapper.selectById(2L)).thenReturn(destination(2L));
        service.getById(2L);
        verifyNoInteractions(tagMapper);
    }

    @Test
    void destinationList_emptyResultNeverCallsBatchTagQuery() {
        DestinationServiceImpl service = new DestinationServiceImpl(destinationMapper, tourMapper, tagMapper);
        when(destinationMapper.selectAllActive()).thenReturn(List.of());

        List<Destination> result = service.getAllActive();

        assertTrue(result.isEmpty());
        verifyNoInteractions(tagMapper);
    }

    @Test
    void favorites_useBatchEntityAndTagQueries_withoutPerItemSelectById() {
        FavoriteServiceImpl service = new FavoriteServiceImpl(
                userFavoriteMapper, userBehaviorLogMapper, tourMapper, destinationMapper, tagMapper, null);
        when(userFavoriteMapper.selectByUserId(42L, null)).thenReturn(List.of(
                favorite("tour", 10L), favorite("tour", 11L),
                favorite("destination", 1L), favorite("destination", 2L)));
        when(tourMapper.selectByIds(anyList())).thenReturn(List.of(tour(10L, 1L), tour(11L, 1L)));
        when(destinationMapper.selectByIds(anyList())).thenReturn(List.of(destination(1L), destination(2L)));
        when(tagMapper.selectByTourIds(anyList())).thenReturn(List.of(
                entityTag(10L, 21L, "亲子", "tour"),
                entityTag(11L, 22L, "徒步", "tour")
        ));
        when(tagMapper.selectByDestinationIds(anyList())).thenReturn(List.of(
                entityTag(1L, 11L, "海滩", "destination"),
                entityTag(2L, 12L, "雪山", "destination")
        ));

        FavoriteListResponse response = service.getFavorites(42L, null);

        assertEquals(List.of(10L, 11L), response.getTourIds());
        assertEquals(List.of(1L, 2L), response.getDestinationIds());
        assertEquals(2, response.getTours().size());
        assertEquals(2, response.getDestinations().size());
        assertEquals("亲子", response.getTours().get(0).getTags().get(0).getName());
        assertEquals("海滩", response.getDestinations().get(0).getTags().get(0).getName());

        verify(tourMapper, times(1)).selectByIds(anyList());
        verify(tourMapper, never()).selectById(anyLong());
        verify(destinationMapper, times(1)).selectByIds(anyList());
        verify(destinationMapper, never()).selectById(anyLong());
        verify(tagMapper, times(1)).selectByTourIds(anyList());
        verify(tagMapper, never()).selectByTourId(anyLong());
        verify(tagMapper, times(1)).selectByDestinationIds(anyList());
        verify(tagMapper, never()).selectByDestinationId(anyLong());
    }

    @Test
    void favorites_emptyListNeverTouchesEntityOrTagMappers() {
        FavoriteServiceImpl service = new FavoriteServiceImpl(
                userFavoriteMapper, userBehaviorLogMapper, tourMapper, destinationMapper, tagMapper, null);

        when(userFavoriteMapper.selectByUserId(42L, null)).thenReturn(List.of());
        FavoriteListResponse empty = service.getFavorites(42L, null);

        assertTrue(empty.getTours().isEmpty());
        assertTrue(empty.getDestinations().isEmpty());
        verifyNoInteractions(tourMapper, destinationMapper, tagMapper);
    }

    @Test
    void favorites_onlyToursNeverQueriesDestinationBatchInClause() {
        FavoriteServiceImpl service = new FavoriteServiceImpl(
                userFavoriteMapper, userBehaviorLogMapper, tourMapper, destinationMapper, tagMapper, null);
        when(userFavoriteMapper.selectByUserId(42L, null)).thenReturn(List.of(favorite("tour", 10L)));
        when(tourMapper.selectByIds(anyList())).thenReturn(List.of(tour(10L, 1L)));
        when(tagMapper.selectByTourIds(anyList())).thenReturn(List.of(entityTag(10L, 21L, "亲子", "tour")));

        FavoriteListResponse onlyTours = service.getFavorites(42L, null);

        assertEquals(List.of(10L), onlyTours.getTourIds());
        assertTrue(onlyTours.getDestinations().isEmpty());
        verify(tourMapper, times(1)).selectByIds(anyList());
        verify(tagMapper, times(1)).selectByTourIds(anyList());
        verifyNoInteractions(destinationMapper);
        verify(tagMapper, never()).selectByDestinationIds(anyList());
    }

    @Test
    void syncFavorites_batchValidatesTargetsOnce_andSkipsPerItemSelectById() {
        FavoriteServiceImpl service = new FavoriteServiceImpl(
                userFavoriteMapper, userBehaviorLogMapper, tourMapper, destinationMapper, tagMapper, null);
        FavoriteSyncRequest request = new FavoriteSyncRequest();
        request.setItems(List.of(
                new FavoriteSyncItem("tour", 10L),
                new FavoriteSyncItem("TOUR", 10L),
                new FavoriteSyncItem("tour", 999L),
                new FavoriteSyncItem("destination", 1L),
                new FavoriteSyncItem("destination", 2L),
                new FavoriteSyncItem("unknown", 3L)
        ));
        when(tourMapper.selectByIds(anyList())).thenReturn(List.of(tour(10L, 1L)));
        when(destinationMapper.selectByIds(anyList())).thenReturn(List.of(destination(1L)));
        when(userFavoriteMapper.insertIgnore(any(UserFavorite.class))).thenReturn(1);
        when(userFavoriteMapper.selectByUserId(42L, null)).thenReturn(List.of());

        FavoriteListResponse response = service.syncFavorites(42L, request);

        assertNotNull(response);
        ArgumentCaptor<List<Long>> tourIdsCaptor = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<List<Long>> destIdsCaptor = ArgumentCaptor.forClass(List.class);
        verify(tourMapper, times(1)).selectByIds(tourIdsCaptor.capture());
        verify(destinationMapper, times(1)).selectByIds(destIdsCaptor.capture());
        assertEquals(List.of(10L, 999L), tourIdsCaptor.getValue());
        assertEquals(List.of(1L, 2L), destIdsCaptor.getValue());
        verify(tourMapper, never()).selectById(anyLong());
        verify(destinationMapper, never()).selectById(anyLong());
        verify(userFavoriteMapper, times(2)).insertIgnore(any(UserFavorite.class));
        verify(userBehaviorLogMapper, times(2)).insert(any(UserBehaviorLog.class));
    }
}

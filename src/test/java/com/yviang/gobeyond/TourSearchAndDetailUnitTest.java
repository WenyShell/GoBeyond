package com.yviang.gobeyond;

import com.yviang.gobeyond.controller.DestinationController;
import com.yviang.gobeyond.controller.TourController;
import com.yviang.gobeyond.dto.TourQueryRequest;
import com.yviang.gobeyond.entity.Destination;
import com.yviang.gobeyond.entity.Itinerary;
import com.yviang.gobeyond.entity.Tag;
import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.exception.GlobalExceptionHandler;
import com.yviang.gobeyond.mapper.DestinationMapper;
import com.yviang.gobeyond.mapper.TagMapper;
import com.yviang.gobeyond.mapper.TourMapper;
import com.yviang.gobeyond.service.impl.DestinationServiceImpl;
import com.yviang.gobeyond.service.impl.TourServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class TourSearchAndDetailUnitTest {

    @Mock
    private TourMapper tourMapper;
    @Mock
    private TagMapper tagMapper;
    @Mock
    private DestinationMapper destinationMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TourServiceImpl tourService = new TourServiceImpl(tourMapper, tagMapper);
        DestinationServiceImpl destinationService = new DestinationServiceImpl(destinationMapper, tourMapper, tagMapper);

        mockMvc = MockMvcBuilders.standaloneSetup(
                        new TourController(tourService),
                        new DestinationController(destinationService)
                )
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void queryTours_supportsMultiCriteriaAndPagination() throws Exception {
        Tour tour = new Tour();
        tour.setId(10L);
        tour.setDestinationId(10L);
        tour.setDestinationName("川西稻城亚丁");
        tour.setTitle("川西稻城亚丁三神山6日户外轻徒步");
        tour.setPrice(new BigDecimal("4499.00"));
        tour.setDurationDays(6);

        Tag tag = new Tag();
        tag.setId(27L);
        tag.setName("户外轻徒步");

        when(tourMapper.countActiveTours(any(TourQueryRequest.class))).thenReturn(1L);
        when(tourMapper.queryActiveTours(any(TourQueryRequest.class))).thenReturn(List.of(tour));
        when(tagMapper.selectByTourId(10L)).thenReturn(List.of(tag));

        mockMvc.perform(get("/api/tours")
                        .param("q", "川西")
                        .param("destinationId", "10")
                        .param("tagId", "27")
                        .param("minPrice", "2000")
                        .param("maxPrice", "5000")
                        .param("minDays", "4")
                        .param("maxDays", "6")
                        .param("sort", "price_asc")
                        .param("page", "1")
                        .param("size", "12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(12))
                .andExpect(jsonPath("$.data.list[0].id").value(10))
                .andExpect(jsonPath("$.data.list[0].tags[0].name").value("户外轻徒步"));

        ArgumentCaptor<TourQueryRequest> captor = ArgumentCaptor.forClass(TourQueryRequest.class);
        verify(tourMapper).queryActiveTours(captor.capture());
        TourQueryRequest captured = captor.getValue();
        assertEquals("川西", captured.getKeyword());
        assertEquals(10L, captured.getDestinationId());
        assertEquals(27L, captured.getTagId());
        assertEquals(new BigDecimal("2000"), captured.getMinPrice());
        assertEquals(new BigDecimal("5000"), captured.getMaxPrice());
        assertEquals(4, captured.getMinDays());
        assertEquals(6, captured.getMaxDays());
        assertEquals("price_asc", captured.getSort());
    }

    @Test
    void tourDetailAndItinerariesAndDestinationDetail_returnEnrichedRelations() throws Exception {
        Tour tour = new Tour();
        tour.setId(1L);
        tour.setDestinationId(1L);
        tour.setTitle("三亚亚龙湾蔚蓝海岛5日纯玩游");
        tour.setPrice(new BigDecimal("3299.00"));

        Itinerary day1 = new Itinerary();
        day1.setId(100L);
        day1.setTourId(1L);
        day1.setDayNumber(1);
        day1.setTitle("抵达三亚");

        Tag tag = new Tag();
        tag.setId(17L);
        tag.setName("纯玩团");

        when(tourMapper.selectById(1L)).thenReturn(tour);
        when(tourMapper.selectTourItinerary(1L)).thenReturn(List.of(day1));
        when(tagMapper.selectByTourId(1L)).thenReturn(List.of(tag));

        mockMvc.perform(get("/api/tours/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.itineraries[0].dayNumber").value(1))
                .andExpect(jsonPath("$.data.tags[0].name").value("纯玩团"));

        mockMvc.perform(get("/api/tours/1/itineraries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data[0].title").value("抵达三亚"));

        Destination dest = new Destination();
        dest.setId(1L);
        dest.setName("三亚");
        when(destinationMapper.selectById(1L)).thenReturn(dest);
        when(destinationMapper.selectDestinationTags(1L)).thenReturn(List.of(tag));
        when(tourMapper.selectByDestinationId(1L)).thenReturn(List.of(tour));

        mockMvc.perform(get("/api/destinations/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.tours[0].id").value(1))
                .andExpect(jsonPath("$.data.tags[0].name").value("纯玩团"));
    }
}

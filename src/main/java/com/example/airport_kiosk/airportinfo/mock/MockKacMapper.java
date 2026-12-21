package com.example.airport_kiosk.airportinfo.mock;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MockKacMapper {

    List<MockKacFlight> findDepartures(@Param("opsFlightNo") String opsFlightNo,
                                       @Param("depAirport") String depAirport);
}

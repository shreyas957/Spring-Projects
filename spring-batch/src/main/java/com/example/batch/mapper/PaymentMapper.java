package com.example.batch.mapper;

import com.example.batch.domain.Payment;
import com.example.batch.domain.PaymentCsvRow;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Compile-time mapper (MapStruct generates {@code PaymentMapperImpl} into target/generated-sources).
 *
 * <p><b>LEARN:</b> no reflection at runtime, mapping errors show up at compile time, and
 * {@code componentModel = "spring"} makes the generated class a Spring bean.
 */
@Mapper(componentModel = "spring")
public interface PaymentMapper {

    @Mapping(target = "valueDate", source = "valueDate", dateFormat = "yyyy-MM-dd")
    @Mapping(target = "status", constant = "NEW")
    @Mapping(target = "customerName", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    Payment toEntity(PaymentCsvRow row);
}

package com.caiotcruz.mygamelist.model;
import com.caiotcruz.mygamelist.model.enums.GamePlatform;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.*;
import java.util.stream.Collectors;

@Converter
public class PlatformSetConverter implements AttributeConverter<Set<GamePlatform>,String> {
    @Override public String convertToDatabaseColumn(Set<GamePlatform> values) {
        return values==null ? "" : values.stream().sorted().map(Enum::name).collect(Collectors.joining(","));
    }
    @Override public Set<GamePlatform> convertToEntityAttribute(String value) {
        Set<GamePlatform> result=EnumSet.noneOf(GamePlatform.class);
        if(value!=null && !value.isBlank())for(String item:value.split(","))result.add(GamePlatform.valueOf(item));
        return result;
    }
}

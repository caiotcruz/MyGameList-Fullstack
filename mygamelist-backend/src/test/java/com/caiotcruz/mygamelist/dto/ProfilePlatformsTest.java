package com.caiotcruz.mygamelist.dto;
import org.junit.jupiter.api.Test;
import com.caiotcruz.mygamelist.model.*;
import com.caiotcruz.mygamelist.model.enums.GamePlatform;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class ProfilePlatformsTest {
 @Test void selectionRoundTripsAndEmptyIsExplicitlySupported(){
  var converter=new PlatformSetConverter();var platforms=EnumSet.of(GamePlatform.STEAM,GamePlatform.NINTENDO);
  assertEquals(platforms,converter.convertToEntityAttribute(converter.convertToDatabaseColumn(platforms)));
  assertEquals("",converter.convertToDatabaseColumn(Set.of()));assertTrue(converter.convertToEntityAttribute("").isEmpty());
  User user=new User();assertTrue(PublicUserDTO.from(user).displayedPlatforms().isEmpty());
  user.setDisplayedPlatforms(platforms);assertEquals(2,PublicUserDTO.from(user).displayedPlatforms().size());
 }
 @Test void nullPlatformElementIsRejected(){
  try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()){
   var values=new HashSet<GamePlatform>();values.add(null);
   assertFalse(factory.getValidator().validate(new UserProfileDTO(null,null,null,null,null,values)).isEmpty());
  }
 }
}

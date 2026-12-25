package optimus.platform;

import java.lang.annotation.*;

@Retention(RetentionPolicy.CLASS)
@Target({ElementType.CONSTRUCTOR})
public @interface entity {
  int schemaVersion() default 0;
}

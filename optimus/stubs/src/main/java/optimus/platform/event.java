package optimus.platform;

import java.lang.annotation.*;

@Retention(RetentionPolicy.CLASS)
@Target({ElementType.CONSTRUCTOR})
public @interface event {
  boolean projected() default false;
  boolean contained() default false;
}

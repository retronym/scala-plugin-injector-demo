package optimus.platform;

import java.lang.annotation.*;

@Retention(RetentionPolicy.CLASS)
@Target({ElementType.CONSTRUCTOR})
public @interface stored {
  boolean childToParent() default false;
  boolean projected() default false;
  boolean fullTextSearch() default false;
  boolean monoTemporal() default false;
}

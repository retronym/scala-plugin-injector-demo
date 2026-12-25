package optimus.platform;

import java.lang.annotation.*;

@Retention(RetentionPolicy.CLASS)
@Target({ElementType.METHOD})
public @interface indexed {
  boolean unique() default false;
  boolean queryable() default true;
  boolean queryByEref() default false;
}

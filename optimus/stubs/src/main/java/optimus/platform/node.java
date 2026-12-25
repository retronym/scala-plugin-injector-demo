package optimus.platform;

import java.lang.annotation.*;

@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.CONSTRUCTOR, ElementType.METHOD, ElementType.TYPE})
public @interface node {
  boolean tweak() default false;
  boolean exposeArgTypes() default false;
}

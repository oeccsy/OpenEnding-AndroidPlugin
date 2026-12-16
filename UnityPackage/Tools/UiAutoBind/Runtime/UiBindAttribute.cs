using System;

namespace Oeccsy.UiAutoBind
{
    [AttributeUsage(AttributeTargets.Field | AttributeTargets.Property)]
    public class UiBindAttribute : Attribute
    {
        public string Name { get; }

        public UiBindAttribute(string name = null)
        {
            Name = name;
        }
    }
}

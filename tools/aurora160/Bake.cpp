// Standalone, offline Vulkan compute renderer. No native code ships in the icon APK.
#define WIN32_LEAN_AND_MEAN
#define VK_NO_PROTOTYPES
#include <windows.h>
#include <vulkan/vulkan.h>
#include <cstdio>
#include <vector>
#include <fstream>
#include <stdexcept>
#include <cstring>

static HMODULE vulkan;
#define API(fn) auto fn = reinterpret_cast<PFN_##fn>(GetProcAddress(vulkan,#fn)); if(!fn) throw std::runtime_error(#fn)
#define CHECK(call) do { if ((call)!=VK_SUCCESS) throw std::runtime_error(#call); } while (0)
static std::vector<uint32_t> readWords(const char* path) {
    std::ifstream in(path, std::ios::binary|std::ios::ate);
    if(!in || in.tellg()<=0 || size_t(in.tellg())%4) throw std::runtime_error(path);
    std::vector<uint32_t> data(size_t(in.tellg())/4);
    in.seekg(0);
    if(!in.read(reinterpret_cast<char*>(data.data()),data.size()*4)) throw std::runtime_error(path);
    return data;
}

int main() try {
    vulkan=LoadLibraryExW(L"vulkan-1.dll",nullptr,LOAD_LIBRARY_SEARCH_SYSTEM32);
    if(!vulkan) throw std::runtime_error("Vulkan runtime unavailable");
    API(vkCreateInstance); API(vkEnumeratePhysicalDevices); API(vkGetPhysicalDeviceProperties);
    API(vkGetPhysicalDeviceQueueFamilyProperties); API(vkGetPhysicalDeviceMemoryProperties);
    API(vkCreateDevice); API(vkGetDeviceQueue); API(vkCreateBuffer); API(vkGetBufferMemoryRequirements);
    API(vkAllocateMemory); API(vkBindBufferMemory); API(vkMapMemory); API(vkCreateDescriptorSetLayout);
    API(vkCreateDescriptorPool); API(vkAllocateDescriptorSets); API(vkUpdateDescriptorSets);
    API(vkCreateShaderModule); API(vkCreatePipelineLayout); API(vkCreateComputePipelines);
    API(vkCreateCommandPool); API(vkAllocateCommandBuffers); API(vkBeginCommandBuffer);
    API(vkCmdBindPipeline); API(vkCmdBindDescriptorSets); API(vkCmdDispatch); API(vkCmdPipelineBarrier);
    API(vkEndCommandBuffer); API(vkQueueSubmit); API(vkQueueWaitIdle);
    API(vkDestroyCommandPool); API(vkDestroyShaderModule); API(vkDestroyPipelineLayout);
    API(vkDestroyDescriptorSetLayout); API(vkDestroyDescriptorPool); API(vkDestroyPipeline);
    API(vkUnmapMemory); API(vkDestroyBuffer); API(vkFreeMemory); API(vkDestroyDevice); API(vkDestroyInstance);
    auto src=readWords("shapes.raw"), code=readWords("aurora.spv");
    constexpr uint32_t count=160, pixels=256*256;
    if(src.size() != count*(pixels+1)) throw std::runtime_error("Incorrect mask size");
    VkApplicationInfo app{VK_STRUCTURE_TYPE_APPLICATION_INFO};
    app.pApplicationName="KaiStudio Aurora"; app.apiVersion=VK_API_VERSION_1_1;
    VkInstanceCreateInfo ci{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO}; ci.pApplicationInfo=&app;
    VkInstance instance;
    CHECK(vkCreateInstance(&ci,nullptr,&instance));
    uint32_t n=0; CHECK(vkEnumeratePhysicalDevices(instance,&n,nullptr));
    std::vector<VkPhysicalDevice> list(n);
    CHECK(vkEnumeratePhysicalDevices(instance,&n,list.data()));
    VkPhysicalDevice gpu=VK_NULL_HANDLE;
    for(auto g:list) {
        VkPhysicalDeviceProperties props{}; vkGetPhysicalDeviceProperties(g,&props);
        if(props.deviceType==VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU) {
            gpu=g; std::printf("Vulkan renderer: %s\n",props.deviceName); break;
        }
    }
    if(!gpu) throw std::runtime_error("No discrete GPU");
    vkGetPhysicalDeviceQueueFamilyProperties(gpu,&n,nullptr);
    std::vector<VkQueueFamilyProperties> families(n);
    vkGetPhysicalDeviceQueueFamilyProperties(gpu,&n,families.data());
    uint32_t family=0;
    while(family<n && !(families[family].queueFlags & VK_QUEUE_COMPUTE_BIT)) ++family;
    if(family==n) throw std::runtime_error("Missing compute queue");
    float priority=.35f;
    VkDeviceQueueCreateInfo q{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
    q.queueFamilyIndex=family; q.queueCount=1; q.pQueuePriorities=&priority;
    VkDeviceCreateInfo dev{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
    dev.queueCreateInfoCount=1; dev.pQueueCreateInfos=&q;
    VkDevice device; CHECK(vkCreateDevice(gpu,&dev,nullptr,&device));
    VkQueue queue; vkGetDeviceQueue(device,family,0,&queue);
    VkPhysicalDeviceMemoryProperties memory{}; vkGetPhysicalDeviceMemoryProperties(gpu,&memory);
    VkBuffer buffers[2]; VkDeviceMemory allocations[2]; void* mapped[2];
    VkDeviceSize sizes[2]={src.size()*4,count*pixels*4};
    VkDescriptorSetLayoutBinding bindings[2]{};
    VkDescriptorBufferInfo infos[2]{};
    for(uint32_t i=0;i<2;++i) {
        VkBufferCreateInfo b{VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO};
        b.size=sizes[i]; b.usage=VK_BUFFER_USAGE_STORAGE_BUFFER_BIT;
        CHECK(vkCreateBuffer(device,&b,nullptr,&buffers[i]));
        VkMemoryRequirements req{}; vkGetBufferMemoryRequirements(device,buffers[i],&req);
        VkMemoryAllocateInfo a{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
        a.allocationSize=req.size;
        const auto flags=VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT|VK_MEMORY_PROPERTY_HOST_COHERENT_BIT;
        for(;a.memoryTypeIndex<memory.memoryTypeCount;++a.memoryTypeIndex) {
            uint32_t t=a.memoryTypeIndex;
            if((req.memoryTypeBits&(1u<<t)) && (memory.memoryTypes[t].propertyFlags&flags)==flags) break;
        }
        if(a.memoryTypeIndex==memory.memoryTypeCount) throw std::runtime_error("No host visible buffers");
        CHECK(vkAllocateMemory(device,&a,nullptr,&allocations[i]));
        CHECK(vkBindBufferMemory(device,buffers[i],allocations[i],0));
        CHECK(vkMapMemory(device,allocations[i],0,sizes[i],0,&mapped[i]));
        bindings[i]={i,VK_DESCRIPTOR_TYPE_STORAGE_BUFFER,1,VK_SHADER_STAGE_COMPUTE_BIT,nullptr};
        infos[i]={buffers[i],0,sizes[i]};
    }
    std::memcpy(mapped[0],src.data(),sizes[0]);
    VkDescriptorSetLayoutCreateInfo li{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO};
    li.bindingCount=2; li.pBindings=bindings;
    VkDescriptorSetLayout layout; CHECK(vkCreateDescriptorSetLayout(device,&li,nullptr,&layout));
    VkDescriptorPoolSize ps{VK_DESCRIPTOR_TYPE_STORAGE_BUFFER,2};
    VkDescriptorPoolCreateInfo pi{VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
    pi.maxSets=1; pi.poolSizeCount=1; pi.pPoolSizes=&ps;
    VkDescriptorPool pool; CHECK(vkCreateDescriptorPool(device,&pi,nullptr,&pool));
    VkDescriptorSetAllocateInfo alloc{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
    alloc.descriptorPool=pool; alloc.descriptorSetCount=1; alloc.pSetLayouts=&layout;
    VkDescriptorSet set; CHECK(vkAllocateDescriptorSets(device,&alloc,&set));
    VkWriteDescriptorSet updates[2]{};
    for(uint32_t i=0;i<2;++i) {
        updates[i].sType=VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET; updates[i].dstSet=set; updates[i].dstBinding=i;
        updates[i].descriptorCount=1; updates[i].descriptorType=VK_DESCRIPTOR_TYPE_STORAGE_BUFFER; updates[i].pBufferInfo=&infos[i];
    }
    vkUpdateDescriptorSets(device,2,updates,0,nullptr);
    VkShaderModuleCreateInfo si{VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO};
    si.codeSize=code.size()*4; si.pCode=code.data();
    VkShaderModule shader; CHECK(vkCreateShaderModule(device,&si,nullptr,&shader));
    VkPipelineLayoutCreateInfo l{VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO}; l.setLayoutCount=1; l.pSetLayouts=&layout;
    VkPipelineLayout pipelineLayout; CHECK(vkCreatePipelineLayout(device,&l,nullptr,&pipelineLayout));
    VkComputePipelineCreateInfo pc{VK_STRUCTURE_TYPE_COMPUTE_PIPELINE_CREATE_INFO};
    pc.layout=pipelineLayout; pc.stage.sType=VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO;
    pc.stage.stage=VK_SHADER_STAGE_COMPUTE_BIT; pc.stage.module=shader; pc.stage.pName="main";
    VkPipeline pipeline; CHECK(vkCreateComputePipelines(device,VK_NULL_HANDLE,1,&pc,nullptr,&pipeline));
    VkCommandPoolCreateInfo cp{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO}; cp.queueFamilyIndex=family;
    VkCommandPool commands; CHECK(vkCreateCommandPool(device,&cp,nullptr,&commands));
    VkCommandBufferAllocateInfo ai{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
    ai.commandPool=commands; ai.commandBufferCount=1; ai.level=VK_COMMAND_BUFFER_LEVEL_PRIMARY;
    VkCommandBuffer cb; CHECK(vkAllocateCommandBuffers(device,&ai,&cb));
    VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
    CHECK(vkBeginCommandBuffer(cb,&begin));
    vkCmdBindPipeline(cb,VK_PIPELINE_BIND_POINT_COMPUTE,pipeline);
    vkCmdBindDescriptorSets(cb,VK_PIPELINE_BIND_POINT_COMPUTE,pipelineLayout,0,1,&set,0,nullptr);
    vkCmdDispatch(cb,32,32,count);
    VkMemoryBarrier barrier{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
    barrier.srcAccessMask=VK_ACCESS_SHADER_WRITE_BIT; barrier.dstAccessMask=VK_ACCESS_HOST_READ_BIT;
    vkCmdPipelineBarrier(cb,VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,VK_PIPELINE_STAGE_HOST_BIT,0,1,&barrier,0,nullptr,0,nullptr);
    CHECK(vkEndCommandBuffer(cb));
    VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO}; submit.commandBufferCount=1; submit.pCommandBuffers=&cb;
    CHECK(vkQueueSubmit(queue,1,&submit,VK_NULL_HANDLE)); CHECK(vkQueueWaitIdle(queue));
    std::ofstream out("faces.raw",std::ios::binary);
    if(!out.write((char*)mapped[1],sizes[1])) throw std::runtime_error("Cannot save surfaces");
    out.close();
    vkDestroyCommandPool(device,commands,nullptr); vkDestroyPipeline(device,pipeline,nullptr);
    vkDestroyPipelineLayout(device,pipelineLayout,nullptr); vkDestroyShaderModule(device,shader,nullptr);
    vkDestroyDescriptorPool(device,pool,nullptr); vkDestroyDescriptorSetLayout(device,layout,nullptr);
    for(int i=0;i<2;++i) {
        vkUnmapMemory(device,allocations[i]); vkDestroyBuffer(device,buffers[i],nullptr); vkFreeMemory(device,allocations[i],nullptr);
    }
    vkDestroyDevice(device,nullptr); vkDestroyInstance(instance,nullptr);
    std::printf("%d rendered tiles\n",count);
    return 0;
} catch(const std::exception& e) { std::fprintf(stderr,"%s\n",e.what()); return 1; }
